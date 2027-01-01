def f(p,a,b):
    s=open(p).read(); assert s.count(a)==1,(p,a); open(p,'w').write(s.replace(a,b))
S='shared/src/jvmSharedMain/kotlin/com/music/bitchord/data/'
p=S+'spotify/SpotifyLibrary.kt'
f(p,'    private fun gql(operation: String, hash: String, variables: JsonObject, headers: Map<String, String>): JsonObject {\n',
'''    @Volatile
    var testServer: ((String, JsonObject) -> String)? = null

    private fun gql(operation: String, hash: String, variables: JsonObject, headers: Map<String, String>): JsonObject {
        testServer?.let { return json.parseToJsonElement(it(operation, variables)).jsonObject }
''')
f(S+'YtMusicRepository.kt','''    suspend fun search(query: String, filter: SearchFilter): Result<List<SearchResult>> =
        searchPage''','''    @Volatile
    var testSearch: ((String) -> Result<List<SearchResult>>)? = null

    suspend fun search(query: String, filter: SearchFilter): Result<List<SearchResult>> =
        testSearch?.invoke(query) ?: searchPage''')
p='app/build.gradle.kts'
s=open(p).read()
s=s.replace('    testImplementation("junit:junit:4.13.2")','    testImplementation("junit:junit:4.13.2")\n    testImplementation("org.robolectric:robolectric:4.16")')
s=s.replace('        unitTests {\n','        unitTests {\n            isIncludeAndroidResources = true\n',1)
open(p,'w').write(s)
