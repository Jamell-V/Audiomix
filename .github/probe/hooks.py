p='app/build.gradle.kts'
s=open(p).read()
s=s.replace('    testImplementation("junit:junit:4.13.2")','    testImplementation("junit:junit:4.13.2")\n    testImplementation("org.robolectric:robolectric:4.16")')
s=s.replace('        unitTests {\n','        unitTests {\n            isIncludeAndroidResources = true\n',1)
open(p,'w').write(s)
