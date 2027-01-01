import json,urllib.request,urllib.error
def go(name,host,client,ua,ep,body):
    c=dict(client,hl="en",gl="US")
    try:
        r=urllib.request.Request("https://%s/youtubei/v1/%s?prettyPrint=false"%(host,ep),json.dumps(dict(body,context={"client":c})).encode(),{"User-Agent":ua,"Content-Type":"application/json","Origin":"https://"+host})
        d=json.load(urllib.request.urlopen(r,timeout=20))
        st=d.get("playabilityStatus",{})
        print(name,"OK",st.get("status"),st.get("reason"),len(d.get("streamingData",{}).get("adaptiveFormats",[])))
    except urllib.error.HTTPError as e: print(name,"HTTP",e.code)
    except Exception as e: print(name,repr(e))
W="Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"
web={"clientName":"WEB_REMIX","clientVersion":"1.20261220.01.00"}
V="com.google.visionos.youtube/1.02(RealityDevice14,1; U; CPU visionOS 25_6_0 like Mac OS X; US)"
vis={"clientName":"VISIONOS","clientVersion":"1.02","osName":"visionOS","osVersion":"25.6.0.23O471"}
A="com.google.android.apps.youtube.vr.oculus/1.61.48 (Linux; U; Android 12; Quest 3) gzip"
vr={"clientName":"ANDROID_VR","clientVersion":"1.61.48","osName":"Android","osVersion":"12"}
p={"videoId":"dQw4w9WgXcQ","contentCheckOk":True,"racyCheckOk":True}
go("web-search","music.youtube.com",web,W,"search",{"query":"hello"})
go("visionos-visitor","www.youtube.com",vis,V,"visitor_id",{})
go("visionos-player","www.youtube.com",vis,V,"player",p)
go("visionos-player-gapis","youtubei.googleapis.com",vis,V,"player",p)
go("vr-player","www.youtube.com",vr,A,"player",p)
