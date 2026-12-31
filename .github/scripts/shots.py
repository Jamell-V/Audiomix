import os, re, subprocess, time, glob

def adb(*a, out=False):
    r = subprocess.run(['adb', *a], capture_output=True, check=False)
    return r.stdout if out else None

def shot(name):
    time.sleep(3)
    open(f'shots/{name}.png', 'wb').write(adb('exec-out', 'screencap', '-p', out=True))

def find(label):
    adb('shell', 'uiautomator', 'dump', '/sdcard/u.xml')
    xml = adb('shell', 'cat', '/sdcard/u.xml', out=True).decode('utf8', 'ignore')
    for node in re.findall(r'<node [^>]*>', xml):
        if f'text="{label}"' in node or f'content-desc="{label}"' in node:
            x1, y1, x2, y2 = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node).groups())
            return (x1 + x2) // 2, (y1 + y2) // 2

def tap(label):
    at = find(label)
    print(label, at)
    if at: adb('shell', 'input', 'tap', str(at[0]), str(at[1]))
    time.sleep(2)

os.makedirs('shots', exist_ok=True)
apk = glob.glob('app/build/outputs/apk/release/*.apk')[0]
print(adb('install', apk, out=True))
adb('shell', 'am', 'start', '-n', 'com.flashpoint.news/.MainActivity')
time.sleep(35)
shot('01-home')
def inp(*a): adb('shell', 'input', *a); time.sleep(2)
inp('tap', '540', '1500'); inp('tap', '540', '1500'); time.sleep(18); shot('02-story')
shot('02b-open')
def hold(): inp('swipe', '430', '1870', '430', '1870', '1300')
def swipe(label):
    at = find(label)
    print(label, at)
    if at: inp('swipe', '860', str(at[1]), '200', str(at[1]), '250')
hold(); shot('03-popup')
swipe('Copy'); shot('04-page2')
swipe('Select all'); shot('05-page3')
swipe('Ask Gemini'); shot('06-page4')
tap('Read aloud'); hold(); tap('Underline'); shot('07-underline')
tap('Colour 4'); shot('08-marked')
hold(); swipe('Remove'); swipe('Select all'); tap('Ask ChatGPT'); time.sleep(5); shot('09-chatgpt')
open('shots/log.txt', 'wb').write(adb('logcat', '-d', '-s', 'AndroidRuntime:E', 'Flashpoint:E', out=True))
