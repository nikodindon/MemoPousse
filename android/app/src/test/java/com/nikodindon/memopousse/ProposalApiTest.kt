package com.nikodindon.memopousse

import com.nikodindon.memopousse.data.RawCapture
import com.nikodindon.memopousse.knowledge.*
import com.nikodindon.memopousse.proposals.*
import com.nikodindon.memopousse.sync.Credentials
import org.json.*
import org.junit.*
import org.junit.Assert.*
import java.util.UUID

class ProposalApiTest {
    private val id get() = UUID.randomUUID().toString()
    private val source = RawCapture(UUID.randomUUID().toString(), "🌱 日本 Source exacte.",1000)
    private val requestId = UUID.randomUUID().toString()
    private val resultId = UUID.randomUUID().toString()
    private lateinit var server: LoopbackServer
    private lateinit var auth: Credentials
    private val api = HttpKnowledgeApi(true,1000)
    private var code = 200
    private var response = ""
    private var body = ""
    @Before fun start() { server = LoopbackServer(); server.handler = { body=it.body; Reply(code,response) }; auth=Credentials("http://127.0.0.1:${server.port}","synthetic-token-" + "x".repeat(32)) }
    @After fun close() { server.close() }
    private fun batch() = JSONObject().put("id",requestId).put("result_id",resultId).put("capture_id",source.id).put("result_revision",2)
        .put("source_revision",1).put("source_hash",ProposalRules.hash(source.originalText)).put("knowledge_hash","a".repeat(64))
        .put("provider_fingerprint","b".repeat(64)).put("extraction_fingerprint","c".repeat(64)).put("extraction_job_id",id)
        .put("extraction_run_id",id).put("provider_kind","self_hosted").put("model","synthetic").put("prompt_version","memopousse-cards-1").put("schema_version",1)
        .put("state","SUCCEEDED").put("error_code","").put("proposals",JSONArray().put(JSONObject().put("id",id).put("request_id",requestId)
            .put("question","Question ?").put("answer","Réponse 🌱").put("evidence",source.originalText).put("source_start",0)
            .put("source_end",source.originalText.codePointCount(0,source.originalText.length))))
    @Test fun parsesProvenanceAndChecksUnicodeSourceBounds() {
        response=batch().toString(); val value=api.cardRequest(auth,source,requestId)
        assertEquals(2L,value.resultRevision); assertEquals(source.originalText,value.proposals.single().provenance.evidence)
    }
    @Test fun requestCarriesSeparateConsentAndStableIdentityButNoProviderUrl() {
        response=batch().put("state","QUEUED").put("proposals",JSONArray()).toString(); code=202
        api.requestCards(auth,source,LocalCardRequest(requestId,source.id,resultId,2,1,"epoch","b".repeat(64),false))
        val json=JSONObject(body);assertTrue(json.getBoolean("consent"));assertFalse(json.getBoolean("remote_consent"))
        assertEquals(requestId,json.getString("request_id"));assertFalse(json.has("provider_url"))
    }
    @Test fun refusesStaleSourceAndUngroundedResponse() {
        for (value in listOf(batch().put("source_hash","d".repeat(64)),batch().put("source_revision",2))) {
            response=value.toString();try { api.cardRequest(auth,source,requestId);fail("Source changed") } catch (e:AiProblem) { assertEquals(AiFailure.SOURCE_CHANGED,e.reason) }
        }
        val value=batch();value.getJSONArray("proposals").getJSONObject(0).put("evidence","Invented");response=value.toString()
        try { api.cardRequest(auth,source,requestId);fail("Ungrounded") } catch (e:AiProblem) { assertEquals(AiFailure.INCOMPATIBLE,e.reason) }
    }
    @Test fun mapsAuthenticationQuotasAndTemporaryErrorsWithoutRawPayload() {
        for ((status,reason) in listOf(401 to AiFailure.AUTH,409 to AiFailure.CONFLICT,429 to AiFailure.LIMITED,503 to AiFailure.UNAVAILABLE,500 to AiFailure.UNREACHABLE)) {
            code=status;response="{}";try { api.cardRequest(auth,source,requestId);fail("Failure") } catch(e:AiProblem) { assertEquals(reason,e.reason) }
        }
    }
}
