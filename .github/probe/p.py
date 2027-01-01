import json,urllib.request,urllib.error
UA="com.google.visionos.youtube/1.02(RealityDevice14,1; U; CPU visionOS 25_6_0 like Mac OS X; US)"
def post(ep,body,vis):
    c={"clientName":"VISIONOS","clientVersion":"1.02","clientScreen":"WATCH","platform":"MOBILE","deviceMake":"Apple","deviceModel":"RealityDevice14,1","osName":"visionOS","osVersion":"25.6.0.23O471","hl":"en","gl":"US","utcOffsetMinutes":0}
    if vis:c["visitorData"]=vis
    h={"User-Agent":UA,"Content-Type":"application/json","X-Goog-Api-Format-Version":"2"}
    if vis:h["X-Goog-Visitor-Id"]=vis
    r=urllib.request.Request("https://www.youtube.com/youtubei/v1/%s?prettyPrint=false"%ep,json.dumps(dict(body,context={"client":c})).encode(),h)
    return json.load(urllib.request.urlopen(r,timeout=20))
try:
    vis=post("visitor_id",{},None)["responseContext"]["visitorData"]
    for v in ["dQw4w9WgXcQ","kJQP7kiw5Fk","JGwWNGJdvx8","09R8_2nJtjg"]:
        res=post("player",{"videoId":v,"contentCheckOk":True,"racyCheckOk":True},vis)
        st=res.get("playabilityStatus",{})
        fm=[f for f in res.get("streamingData",{}).get("adaptiveFormats",[]) if f["mimeType"].startswith("audio/")]
        print(v,st.get("status"),st.get("reason"),len(fm),sum("url" in f for f in fm))
        if fm and "url" in fm[-1]:
            for rng in ["bytes=0-200000","bytes=1500000-1700000"]:
                try:
                    x=urllib.request.urlopen(urllib.request.Request(fm[-1]["url"],headers={"User-Agent":UA,"Range":rng}),timeout=20)
                    print("  ",rng,x.status,len(x.read()))
                except Exception as e: print("  ",rng,e)
except urllib.error.HTTPError as e: print("HTTP",e.code,e.read()[:300])
except Exception as e: print(repr(e))
