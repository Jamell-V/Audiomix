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
tap('Settings'); shot('02-settings')
tap('Dark'); shot('03-dark')
tap('Black'); shot('04-black')
tap('Back'); shot('05-home-black')
tap('Subjects'); shot('06-subjects')
tap('Football'); time.sleep(15); shot('07-football')
tap('Settings'); tap('Light'); tap('Liquid'); shot('08-light-liquid')
for _ in range(2): adb('shell', 'input', 'swipe', '540', '1900', '540', '500', '400')
shot('09-settings-lower')
tap('Check for updates'); time.sleep(8)
for _ in range(2): adb('shell', 'input', 'swipe', '540', '1900', '540', '500', '400')
shot('10-check')
open('shots/log.txt', 'wb').write(adb('logcat', '-d', '-s', 'AndroidRuntime:E', 'Flashpoint:E', out=True))
