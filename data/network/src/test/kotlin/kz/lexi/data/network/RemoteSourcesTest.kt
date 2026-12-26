package kz.lexi.data.network

import java.time.*
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import kz.lexi.core.common.*
import kz.lexi.core.model.*
import kz.lexi.data.network.client.*
import kz.lexi.data.network.configuration.*
import kz.lexi.data.network.error.*
import kz.lexi.data.network.remote.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.*
import org.junit.Test

class RemoteSourcesTest : LocalHttpsTest() {
    private val owner = UUID.randomUUID()
    private val id = UUID.randomUUID()
    private val session = UUID.randomUUID()
    private val event = UUID.randomUUID()
    private val instant = Instant.parse("2026-12-21T13:00:00.123456Z")
    private val meta = RecordMeta(instant, instant)
    private val fields = """"user_id":"$owner","created_at":"$instant","updated_at":"$instant","deleted_at":null"""
    private val word = Word(id, owner, Language.ENGLISH, "café", "Қазақша", meta)
    private val row = """{$fields,"server_revision":9,"id":"$id","language":"en","translation_language":"kk","text":"café","translation":"Қазақша","definition":null,"transcription":null,"audio_url":null}"""
    private val profile = """{$fields,"server_revision":1,"display_name":"Әлия"}"""
    private val settings = """{$fields,"server_revision":2,"zone_id":"Asia/Almaty","daily_review_goal":5,"reminder_time":"01:02:03.123456","translation_language":"kk"}"""
    private val progress = """{$fields,"server_revision":8,"word_id":"$id","correct_count":1,"incorrect_count":0,"mastery_percent":10,"next_review_at":"2026-12-24T13:00:00.123456Z","interval_us":259200000000}"""
    private val history = """{$fields,"server_revision":9,"id":"$event","session_id":"$session","word_id":"$id","rating":"GOOD","earned_xp":10,"reviewed_at":"$instant"}"""
    private val review = ReviewHistory(event, owner, session, id, ReviewRating.GOOD, 999, instant.plusNanos(789), meta)
    private val learning = """{$fields,"server_revision":3,"id":"$session","language":"en","started_at":"$instant","ended_at":null}"""
    private var active = true
    private val renewals = mutableListOf<String>()
    private var renewal: AppResult<String> = AppResult.Failure(AuthenticationError.UNAUTHORIZED)
    private val access = object : OwnerAccess {
        override suspend fun <T> authorized(
            owner: UUID, block: suspend (String, () -> Boolean) -> AppResult<T>,
        ): AppResult<T> {
            if (owner != this@RemoteSourcesTest.owner) return AppResult.Failure(AuthenticationError.UNAUTHORIZED)
            return block("test-access") { active }
        }

        override suspend fun renew(owner: UUID, rejected: String): AppResult<String> {
            renewals += rejected
            return renewal
        }
    }

    private val client by lazy { client(executor) }
    private fun client(executor: NetworkExecutor): RemoteClient {
        val tls = http.newBuilder().apply { interceptors().clear() }
            .retryOnConnectionFailure(false).readTimeout(2, TimeUnit.SECONDS)
            .addInterceptor { it.proceed(it.request().scoped(origin.toHttpUrl(), "public", "rest/v1/")) }
            .build()
        val api = RetrofitFactory(tls, networkJson()).create(origin + "rest/v1/").create(PostgrestApi::class.java)
        return RemoteClient(api, executor, access)
    }
    private val words by lazy { WordRemoteSource(client) }
    private val reviews by lazy { ReviewRemoteSource(client) }
    private fun reply(body: String, status: Int = 200) = server.enqueue(json(body).setResponseCode(status))
    private fun <T> AppResult<T>.value(): T = (this as AppResult.Success).value

    @Test fun profileInitializationAndConcurrentInsert() = runBlocking {
        val profiles = UserRemoteSource(client)
        val initial = UserProfile(owner, "Initial", meta)
        reply("[$profile]")
        assertEquals("Әлия", profiles.ensure(initial).value().value.displayName)
        assertEquals(1, server.requestCount)
        reply("[]")
        reply("""{"code":"23505"}""",409)
        reply("[$profile]")
        assertEquals("Әлия", profiles.ensure(initial).value().value.displayName)
        assertEquals("GET",server.takeRequest().method)
        assertEquals("GET",server.takeRequest().method)
        assertEquals("POST",server.takeRequest().method)
        assertEquals("GET",server.takeRequest().method)
    }

    @Test fun settingsTimeAndExplicitNull() = runBlocking {
        val source = SettingsRemoteSource(client)
        reply("[$settings]")
        val saved = checkNotNull(source.own(owner).value()).value
        assertEquals(LocalTime.parse("01:02:03.123456"), saved.reminderTime)
        server.takeRequest()
        reply("["+settings.replace("revision\":2","revision\":3").replace("\"01:02:03.123456\"","null")+"]")
        assertNull(source.update(saved.copy(reminderTime=null),2).value().value.reminderTime)
        val request = server.takeRequest()
        assertEquals("PATCH",request.method)
        assertTrue(request.body.readUtf8().contains("\"reminder_time\":null"))
    }

    @Test fun unicodeCursorAndTombstone() = runBlocking {
        val deleted = row.replace("\"deleted_at\":null","\"deleted_at\":\"$instant\"")
            .replace("revision\":9","revision\":9007199254740993")
            .replace(instant.toString(),"2026-12-21T18:00:00.123456+05:00")
        reply("[$deleted]")
        val remote = words.changes(owner, 5, 1).value().single()
        assertEquals(9007199254740993L, remote.revision)
        assertEquals(instant, remote.value.meta.deletedAt)
        assertEquals(SyncStatus.SYNCED, remote.value.meta.syncStatus)
        assertEquals("Қазақша",remote.value.translation)
        val req = server.takeRequest()
        assertEquals("Bearer test-access",req.getHeader("Authorization"))
        assertEquals("public",req.getHeader("apikey"))
        val url = checkNotNull(req.requestUrl)
        assertEquals("/rest/v1/words",url.encodedPath)
        assertEquals("eq.$owner",url.queryParameter("user_id"))
        assertEquals("server_revision.asc",url.queryParameter("order"))
        assertEquals("gt.5",url.queryParameter("server_revision"))
        assertEquals("1",url.queryParameter("limit"))
        assertFalse(url.queryParameterNames.contains("deleted_at"))
    }

    @Test fun permittedWordWritesOnly() = runBlocking {
        reply("[$row]",201)
        assertEquals(id, words.create(word).value().value.id)
        val create = server.takeRequest()
        assertEquals("return=representation",create.getHeader("Prefer"))
        val body = Json.parseToJsonElement(create.body.readUtf8()).jsonObject
        assertEquals(setOf("user_id","id","language","translation_language","text","translation",
            "definition","transcription","audio_url"),body.keys)
        reply("[$row]")
        words.update(word,8).value()
        val update = server.takeRequest()
        assertEquals("eq.8",update.requestUrl?.queryParameter("server_revision"))
        assertEquals("eq.$id",update.requestUrl?.queryParameter("id"))
        assertFalse(update.body.readUtf8().contains("user_id"))
        reply("["+row.replace("\"deleted_at\":null","\"deleted_at\":\"$instant\"")+"]")
        assertEquals(instant,words.softDelete(owner,id,8,instant).value().value.meta.deletedAt)
        assertEquals(setOf("deleted_at"),Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject.keys)
        reply("[]")
        assertEquals(AppResult.Failure(SyncError.CONFLICT), words.update(word,8))
        reply("""{"code":"23505"}""",409)
        assertEquals(AppResult.Failure(SyncError.CONFLICT), words.create(word))
    }

    @Test fun reviewReplayUsesOriginalEventAndServerReceipt() = runBlocking {
        val requests = List(2) {
            reply("""{"history":$history,"progress":$progress}""")
            val receipt = reviews.commit(review,7).value()
            assertEquals(10,receipt.history.value.earnedXp)
            assertEquals(Duration.ofDays(3),receipt.progress.value.interval)
            assertEquals(8L,receipt.progress.revision)
            val request = server.takeRequest()
            assertEquals("/rest/v1/rpc/commit_review",request.path)
            Json.parseToJsonElement(request.body.readUtf8()).jsonObject
        }
        assertEquals(requests.first(), requests.last())
        assertEquals(setOf("p_word_id","p_session_id","p_event_id","p_rating","p_reviewed_at",
            "p_expected_revision"), requests.first().keys)
        assertEquals(event.toString(),requests.first().getValue("p_event_id").jsonPrimitive.content)
        assertEquals(instant.toString(),requests.first().getValue("p_reviewed_at").jsonPrimitive.content)
        reply("""{"code":"PT409"}""",409)
        assertEquals(AppResult.Failure(SyncError.CONFLICT),reviews.commit(review,7))
    }

    @Test fun missingRpcUsesDirectPostAndDoesNotRetry() = runBlocking {
        reply("""{"code":"PGRST202"}""",404)
        assertEquals(AppResult.Failure(NetworkError.NotFound),reviews.commit(review,0))
        assertEquals(1,server.requestCount)
    }

    @Test fun sessionCreationAndCompletion() = runBlocking {
        val source = SessionRemoteSource(client)
        reply("[$learning]",201)
        source.create(LearningSession(session,owner,Language.ENGLISH,instant,null,meta)).value()
        assertFalse(server.takeRequest().body.readUtf8().contains("ended_at"))
        reply(learning.replace("\"ended_at\":null","\"ended_at\":\"$instant\""))
        assertEquals(instant,source.finish(owner,session,instant).value().value.endedAt)
        val call = server.takeRequest()
        assertEquals("POST",call.method)
        assertEquals("/rest/v1/rpc/finish_session",call.path)
    }

    @Test fun keysetPullDoesNotSkipAcrossPagesOrConcurrentChanges() = runBlocking {
        val source = RemoteChanges(client)
        val start = RemoteCursor(owner)
        assertTrue(source.pull(start,101) is AppResult.Failure)
        assertEquals(0,server.requestCount)
        fun fixture(key: Int, rev: Int) = row.replace(id.toString(), UUID(1,key.toLong()).toString())
            .replace("\"server_revision\":9","\"server_revision\":$rev")
        fun page(body: String) {
            reply("[]")
            reply("[]")
            reply(body)
            repeat(3) { reply("[]") }
        }
        page((1..100).joinToString(",", "[", "]") { fixture(it,it*2) })
        val first = source.pull(start,100).value()
        assertEquals(100,first.word.size)
        assertEquals(start.copy(word=200),first.next)
        // Row 1 changes again. Row 101 is pending, and 102 is new.
        val pending = listOf(fixture(101,202),fixture(1,203),fixture(102,205))
        repeat(2) { reply("[]") }
        reply(pending.toString())
        reply("{}",503)
        assertEquals(AppResult.Failure(NetworkError.Server(503)),source.pull(first.next,100))
        page(pending.toString())
        val second = source.pull(first.next,100).value()
        assertEquals(start.copy(word=205),second.next)
        assertEquals(102,(first.word+second.word).map { it.value.id }.distinct().size)
        assertEquals(listOf(202L,203L,205L),second.word.map { it.revision })
        val requests = List(16) { checkNotNull(server.takeRequest().requestUrl) }
        assertEquals(listOf("gt.0","gt.200","gt.200"),
            requests.filter { it.encodedPath.endsWith("/words") }.map { it.queryParameter("server_revision") })
        assertTrue(requests.all { it.queryParameter("limit") == "100" })
    }

    @Test fun incompleteBatchDoesNotAdvanceAnyCursor() = runBlocking {
        val source = RemoteChanges(client)
        val start = RemoteCursor(owner)
        reply("[$profile]")
        reply("[]")
        reply("{}",503)
        assertEquals(AppResult.Failure(NetworkError.Server(503)),source.pull(start))
        listOf(profile,settings,row,progress,learning,history.replace("revision\":9","revision\":10"))
            .forEach { reply("[$it]") }
        val batch = source.pull(start,1).value()
        assertEquals(RemoteCursor(owner,1,2,9,8,3,10),batch.next)
        repeat(6) { reply("[]") }
        assertEquals(batch.next,source.pull(batch.next).value().next)
        repeat(9) { server.takeRequest() }
        for (n in listOf(1,2,9,8,3,10)) {
            assertEquals("gt.$n",server.takeRequest().requestUrl?.queryParameter("server_revision"))
        }
    }

    @Test fun invalidResponseAndErrors() = runBlocking {
        for ((status,error) in listOf(400 to NetworkError.OtherHttp(400),401 to AuthenticationError.UNAUTHORIZED,
            403 to AuthenticationError.FORBIDDEN,404 to NetworkError.NotFound,409 to SyncError.CONFLICT,
            429 to NetworkError.RateLimited,500 to NetworkError.Server(500))) {
            reply("{}",status)
            assertEquals(AppResult.Failure(error),words.changes(owner))
        }
        for (raw in listOf("{","", "[{}]","[$row,$row]")) {
            reply(raw)
            assertTrue(words.changes(owner) is AppResult.Failure)
        }
        reply("""{"code":"23514"}""",400)
        assertEquals(AppResult.Failure(SyncError.REJECTED), words.create(word))
        reply("",204)
        assertTrue(words.update(word,8) is AppResult.Failure)
    }

    @Test fun ownerMismatchAndStaleEpoch() = runBlocking {
        val other = UUID.randomUUID()
        assertTrue(words.get(other,id) is AppResult.Failure)
        assertEquals(0,server.requestCount)
        reply("["+row.replace(owner.toString(),other.toString())+"]")
        assertEquals(AppResult.Failure(AuthenticationError.FORBIDDEN),words.changes(owner))
        server.takeRequest()
        server.enqueue(json("[$row]").setBodyDelay(200,TimeUnit.MILLISECONDS))
        val call = async(Dispatchers.IO) { words.changes(owner) }
        checkNotNull(server.takeRequest(2,TimeUnit.SECONDS))
        active=false
        assertEquals(AppResult.Failure(AuthenticationError.UNAUTHORIZED),call.await())
    }

    @Test fun datesAndOverdueOfflineProgress() = runBlocking {
        assertEquals(LocalDate.of(2024,2,29),"2024-02-29".cloudDate())
        val due = "2026-12-18T13:00:00.123456Z"
        reply("["+progress.replace("2026-12-24T13:00:00.123456Z",due)+"]")
        val record = checkNotNull(ProgressRemoteSource(client).get(owner,id).value())
        assertEquals(instant,record.serverMeta.createdAt)
        assertEquals(Instant.parse(due),record.value.nextReviewAt)
        assertTrue(record.value.acceptsReviewAt(Instant.parse(due)))
    }

    @Test fun profileAndSettingsCreateOnlyOnAbsence() = runBlocking {
        val user = UserRemoteSource(client)
        reply("[]")
        reply("[$profile]",201)
        val created = user.ensure(UserProfile(owner,"Әлия",meta)).value()
        assertEquals(1L,created.revision)
        reply("["+profile.replace("revision\":1","revision\":2")+"]")
        assertEquals(2L,user.update(created.value,1).value().revision)
        reply("[]")
        reply("[$settings]",201)
        val value = UserSettings(owner,ZoneId.of("Asia/Almaty"),5,LocalTime.parse("01:02:03.123456"),meta)
        assertEquals(value.zoneId,SettingsRemoteSource(client).ensure(value).value().value.zoneId)
        assertEquals(listOf("GET","POST","PATCH","GET","POST"),List(5){ server.takeRequest().method })
    }

    @Test fun lostResponseDoesNotReplayPostAutomatically() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
        assertTrue(reviews.commit(review,7) is AppResult.Failure)
        assertEquals(1,server.requestCount)
        val original = server.takeRequest().body.readUtf8()
        reply("""{"history":$history,"progress":$progress}""")
        assertEquals(event,reviews.commit(review,7).value().history.value.id)
        assertEquals(original,server.takeRequest().body.readUtf8())
    }

    @Test fun timeoutAndApiErrors() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        assertEquals(AppResult.Failure(NetworkError.Timeout),words.changes(owner))
        reply("""{"code":"PGRST301"}""",401)
        assertEquals(AppResult.Failure(AuthenticationError.UNAUTHORIZED),words.changes(owner))
        reply("""{"code":"42501"}""",403)
        assertEquals(AppResult.Failure(AuthenticationError.FORBIDDEN),words.create(word))
        reply("""{"code":"PGRST202"}""",404)
        assertEquals(AppResult.Failure(NetworkError.NotFound),reviews.commit(review,0))
    }

    @Test fun cancelledRequestNeverBecomesEmptyPage() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val call = launch(Dispatchers.IO) { words.changes(owner) }
        checkNotNull(server.takeRequest(2,TimeUnit.SECONDS))
        call.cancelAndJoin()
        assertTrue(call.isCancelled)
    }

    private fun bearer() = server.takeRequest().getHeader("Authorization")
    private val expired = """{"code":"PGRST301"}"""

    @Test fun rejectedTokenIsRenewedOnceForRead() = runBlocking {
        renewal = AppResult.Success("new-access")
        reply(expired,401)
        reply("[$row]")
        assertEquals(id,checkNotNull(words.get(owner,id).value()).value.id)
        assertEquals(listOf("test-access"),renewals)
        assertEquals("Bearer test-access",bearer())
        assertEquals("Bearer new-access",bearer())
    }

    @Test fun secondRejectionIsReturned() = runBlocking {
        renewal = AppResult.Success("new-access")
        repeat(3) { reply(expired,401) }
        assertEquals(AppResult.Failure(AuthenticationError.UNAUTHORIZED),words.get(owner,id))
        assertEquals(2,server.requestCount)
        assertEquals(1,renewals.size)
    }

    @Test fun oneOperationRenewsOnlyOnceAcrossRequests() = runBlocking {
        renewal = AppResult.Success("new-access")
        reply(expired,401)
        reply("[$profile]")
        reply(expired,401)
        assertEquals(AppResult.Failure(AuthenticationError.UNAUTHORIZED),RemoteChanges(client).pull(RemoteCursor(owner)))
        assertEquals(3,server.requestCount)
        assertEquals(1,renewals.size)
    }

    @Test fun rejectedWriteRenewsTokenButIsNotReplayed() = runBlocking {
        renewal = AppResult.Success("new-access")
        reply(expired,401)
        assertEquals(AppResult.Failure(AuthenticationError.UNAUTHORIZED),words.create(word))
        assertEquals(1,server.requestCount)
        assertEquals(1,renewals.size)
    }

    @Test fun failedRenewalDoesNotRepeatRead() = runBlocking {
        for (error in listOf(AuthenticationError.UNAUTHORIZED,NetworkError.Offline)) {
            renewal = AppResult.Failure(error)
            reply(expired,401)
            assertEquals(AppResult.Failure(error),words.get(owner,id))
        }
        assertEquals(2,server.requestCount)
    }

    @Test fun ownerSwitchDuringRenewalStopsRead() = runBlocking {
        server.enqueue(json(expired).setResponseCode(401).setBodyDelay(200,TimeUnit.MILLISECONDS))
        val call = async(Dispatchers.IO) { words.get(owner,id) }
        checkNotNull(server.takeRequest(2,TimeUnit.SECONDS))
        active = false
        assertEquals(AppResult.Failure(AuthenticationError.UNAUTHORIZED),call.await())
        assertEquals(1,server.requestCount)
        assertTrue(renewals.isEmpty())
    }

    @Test fun briefServerFailureIsRetriedForReadOnly() = runBlocking {
        val retrying = WordRemoteSource(client(NetworkExecutor(RetryPolicy(baseMs = 10))))
        reply("{}",503)
        reply("[$row]")
        assertEquals(id,checkNotNull(retrying.get(owner,id).value()).value.id)
        assertEquals(2,server.requestCount)
        reply("{}",503)
        assertEquals(AppResult.Failure(NetworkError.Server(503)),retrying.create(word))
        assertEquals(3,server.requestCount)
        reply("{}",503)
        assertEquals(AppResult.Failure(NetworkError.Server(503)),
            ReviewRemoteSource(client(NetworkExecutor(RetryPolicy(baseMs = 10)))).commit(review,7))
        assertEquals(4,server.requestCount)
    }

    private val preference = """{$fields,"server_revision":4,"mascot":"Luna","theme":"Dark","study_language":"ko","level":"A1","goals":["Travel","Work"],"interests":[],"daily_minutes":15}"""
    private val learner = LearningProfile("Luna", "Dark", Language.KOREAN, "A1", setOf("Work", "Travel"), emptySet(), 15)

    @Test fun preferencesUseRevisionAndOwner() = runBlocking {
        val source = PreferenceRemoteSource(client)
        reply("[]")
        assertNull(source.own(owner).value())
        assertEquals("/rest/v1/learning_preferences", server.takeRequest().requestUrl?.encodedPath)
        reply("[$preference]", 201)
        assertEquals(learner, source.create(owner, learner).value().value)
        val created = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertEquals(setOf("user_id","mascot","theme","study_language","level","goals","interests","daily_minutes"), created.keys)
        reply("[$preference]")
        assertEquals(4L, source.update(owner, learner, 3).value().revision)
        val request = server.takeRequest()
        assertEquals("PATCH", request.method)
        assertEquals("eq.3", request.requestUrl?.queryParameter("server_revision"))
        assertEquals("eq.$owner", request.requestUrl?.queryParameter("user_id"))
        assertFalse(request.body.readUtf8().contains("user_id"))
        reply("[]")
        assertEquals(AppResult.Failure(SyncError.CONFLICT), source.update(owner, learner, 3))
    }

    @Test fun preferencesRejectForeignInvalidAndMissingTable() = runBlocking {
        val source = PreferenceRemoteSource(client)
        reply("[${preference.replace(owner.toString(), UUID.randomUUID().toString())}]")
        assertEquals(AppResult.Failure(AuthenticationError.FORBIDDEN), source.own(owner))
        reply("[${preference.replace("\"ko\"", "\"kk\"")}]")
        assertTrue((source.own(owner) as AppResult.Failure).error is ValidationError)
        reply("[${preference.replace("[\"Travel\",\"Work\"]", "[]")}]")
        assertTrue((source.own(owner) as AppResult.Failure).error is ValidationError)
        reply("""{"code":"PGRST205"}""", 404)
        assertEquals(AppResult.Failure(NetworkError.NotFound), source.own(owner))
    }
}
