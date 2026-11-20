package com.nikodindon.memopousse.integration

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nikodindon.memopousse.MainActivity
import com.nikodindon.memopousse.MemoPousseApplication
import com.nikodindon.memopousse.R
import com.nikodindon.memopousse.backup.*
import com.nikodindon.memopousse.data.*
import com.nikodindon.memopousse.knowledge.*
import com.nikodindon.memopousse.proposals.*
import com.nikodindon.memopousse.review.*
import com.nikodindon.memopousse.sync.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.*
import java.util.concurrent.atomic.AtomicReference

/** All product components use a registered synthetic Room database, never the owner's database. */
@RunWith(AndroidJUnit4::class)
class ProposalPhoneTest {
    private val instrumentation=InstrumentationRegistry.getInstrumentation()
    private val app get()=instrumentation.targetContext.applicationContext as MemoPousseApplication
    private val automation get()=instrumentation.uiAutomation
    private fun nodes(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(n)+(0 until n.childCount).flatMap { n.getChild(it)?.let(::nodes).orEmpty() }
    private fun visible():List<AccessibilityNodeInfo> { automation.clearCache();return automation.rootInActiveWindow?.let(::nodes).orEmpty().filter { it.isVisibleToUser } }
    private fun clickableAncestor(node:AccessibilityNodeInfo):AccessibilityNodeInfo? {
        var current:AccessibilityNodeInfo?=node
        while(current!=null&&!current.isClickable)current=current.parent
        return current
    }
    private fun find(text:String, actionable:Boolean=false)=visible().firstOrNull {
        it.text?.toString()==text && (!actionable || clickableAncestor(it)?.isEnabled==true)
    }
    private fun waitFor(condition:()->Boolean) { val end=SystemClock.uptimeMillis()+20000;while(SystemClock.uptimeMillis()<end) { if(condition())return;SystemClock.sleep(100) };error("Synthetic proposal condition timed out") }
    private fun control(text:String, actionable:Boolean=false):AccessibilityNodeInfo {
        repeat(30) { find(text,actionable)?.let { return it };visible().firstOrNull { it.isScrollable }?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);SystemClock.sleep(150) }
        repeat(30) { find(text,actionable)?.let { return it };visible().firstOrNull { it.isScrollable }?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);SystemClock.sleep(150) }
        error("Missing fixture control: $text")
    }
    private fun click(node:AccessibilityNodeInfo, checkSize:Boolean=true) {
        var n:AccessibilityNodeInfo?=node;while(n!=null&&!n.isClickable)n=n.parent
        checkNotNull(n);check(n.isEnabled)
        if(checkSize) check(android.graphics.Rect().also(n::getBoundsInScreen).height()>=48*app.resources.displayMetrics.density)
        check(n.performAction(AccessibilityNodeInfo.ACTION_CLICK));SystemClock.sleep(300)
    }
    private fun click(id:Int)=click(control(app.getString(id),actionable=true))
    private fun screenshot(name:String) { SystemClock.sleep(500);val bitmap=checkNotNull(automation.takeScreenshot());File(app.cacheDir,"proposal-e2e-$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) };bitmap.recycle() }
    private fun picker(name:String) { waitFor { visible().any { it.packageName?.toString()?.contains("documentsui")==true } };click(control(name),false) }
    @Test fun verifiedKnowledgeToRestorableAcceptedCard()=runBlocking {
        val args=InstrumentationRegistry.getArguments();assumeTrue(args.getString("proposal_e2e")=="true")
        val port=args.getString("proposal_port")!!.toInt();require(port in 1024..65535)
        val tokenFile=File(app.filesDir,"proposal-e2e-token");val token=tokenFile.readText().trim();require(token.length>=32)
        val auth=Credentials("http://127.0.0.1:$port",token)
        val unique=UUID.randomUUID().toString();val sourceName="proposal-e2e-$unique-source.db";val targetName="proposal-e2e-$unique-target.db"
        val source=Room.databaseBuilder(app,CaptureDatabase::class.java,sourceName).build()
        val target=Room.databaseBuilder(app,CaptureDatabase::class.java,targetName).build()
        val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
        var phase by mutableStateOf("knowledge")
        var dark by mutableStateOf(false)
        val backup=AtomicReference<BackupViewModel>()
        val auditModel=AtomicReference<ProposalViewModel>()
        lateinit var auditRemote:ProposalRemote
        var auditResults:List<KnowledgeResult> = emptyList()
        val seen=Collections.newSetFromMap(WeakHashMap<Activity,Boolean>())
        val api=HttpKnowledgeApi(true)
        val captures=CaptureRepository(source)
        val id=UUID.randomUUID().toString()
        val text="[04B2 TEST] Les poulpes possèdent trois cœurs. Deux alimentent les branchies et le troisième le reste du corps."
        lateinit var capture:RawCapture
        lateinit var knowledgeRemote:KnowledgeRemote
        lateinit var proposalRemote:ProposalRemote
        val callbacks=object:Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity:Activity) {
                if(activity !is MainActivity||!seen.add(activity))return
                activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                activity.setContent {
                    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.3f)) {
                    MaterialTheme(colorScheme = if(dark) darkColorScheme() else lightColorScheme()) { Surface(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                        when(phase) {
                            "knowledge" -> {
                                val model:KnowledgeViewModel=viewModel(key="fixture-knowledge",factory=viewModelFactory { initializer { KnowledgeViewModel(knowledgeRemote,true) } })
                                val proposals:ProposalViewModel=viewModel(key="fixture-proposals",factory=viewModelFactory { initializer { ProposalViewModel(ProposalRepository(source),proposalRemote,id) } })
                                CaptureAnalysisContent(model,proposals,{})
                            }
                            "audit" -> {
                                val model:ProposalViewModel=viewModel(key="fixture-audit",factory=viewModelFactory { initializer { ProposalViewModel(ProposalRepository(source),auditRemote,id) } })
                                auditModel.set(model)
                                androidx.compose.foundation.lazy.LazyColumn(contentPadding=PaddingValues(24.dp)) {
                                    item { ProposalPane(model,auditResults,true) }
                                }
                            }
                            "review" -> {
                                val model:ReviewViewModel=viewModel(key="fixture-review",factory=viewModelFactory { initializer { ReviewViewModel(ReviewRepository(source),SavedStateHandle()) } })
                                ReviewArea(model,listOf(capture),{})
                            }
                            else -> {
                                val chosen=if(phase=="export")source else target
                                val model:BackupViewModel=viewModel(key="fixture-backup-$phase",factory=viewModelFactory { initializer { BackupViewModel(BackupRepository(chosen),app.cacheDir) { f->scope.launch { f.delete() };Unit } } })
                                backup.set(model);BackupScreen(model,{})
                            }
                        }
                    } }
                    }
                }
            }
            override fun onActivityCreated(a:Activity,b:Bundle?) {}
            override fun onActivityStarted(a:Activity) {}
            override fun onActivityPaused(a:Activity) {}
            override fun onActivityStopped(a:Activity) {}
            override fun onActivitySaveInstanceState(a:Activity,b:Bundle) {}
            override fun onActivityDestroyed(a:Activity) {}
        }
        var uri:android.net.Uri?=null
        try {
            val service=automation.serviceInfo;service.flags=service.flags or AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;automation.serviceInfo=service
            val cfg=SyncConfig(url=auth.url,enabled=true,encryptedToken="synthetic-fixture",epoch=UUID.randomUUID().toString())
            source.captures().configure(cfg)
            captures.saveWithId(id,text,"fr")
            SyncEngine(captures,HttpSyncApi(true),{auth}).run()
            capture=checkNotNull(source.captures().find(id));assertEquals("SYNCED",capture.syncState)
            val config=withContext(Dispatchers.IO) { api.configuration(auth) }
            withContext(Dispatchers.IO) { api.authorize(auth,config.fingerprint,true,false,false);api.request(auth,capture,config.fingerprint,false) }
            withTimeout(15000) { while(withContext(Dispatchers.IO) { api.analysis(auth,capture).processingState }!="SUCCEEDED")delay(250) }
            knowledgeRemote=object:KnowledgeRemote {
                override suspend fun configuration()=withContext(Dispatchers.IO) { api.configuration(auth) }
                override suspend fun analysis()=withContext(Dispatchers.IO) { api.analysis(auth,capture) }
                override suspend fun authorize(fingerprint:String,enabled:Boolean,cloud:Boolean,automatic:Boolean)=withContext(Dispatchers.IO) { api.authorize(auth,fingerprint,enabled,cloud,automatic) }
                override suspend fun request(fingerprint:String,retry:Boolean,confirmProviderChange:Boolean)=withContext(Dispatchers.IO) { api.request(auth,capture,fingerprint,retry,confirmProviderChange) }
                override suspend fun review(item:KnowledgeResult,action:String,content:String?)=withContext(Dispatchers.IO) { api.review(auth,item,action,content) }
                override suspend fun delete(item:KnowledgeResult)=withContext(Dispatchers.IO) { api.delete(auth,item) }
            }
            proposalRemote=object:ProposalRemote {
                override suspend fun configuration()=withContext(Dispatchers.IO) { api.cardProvider(auth) }
                override suspend fun epoch()=cfg.epoch
                override suspend fun request(local:LocalCardRequest)=withContext(Dispatchers.IO) { api.requestCards(auth,capture,local) }
                override suspend fun requests(resultId:String)=withContext(Dispatchers.IO) { api.cardRequests(auth,capture,resultId) }
                override suspend fun status(requestId:String)=withContext(Dispatchers.IO) { api.cardRequest(auth,capture,requestId) }
            }
            app.registerActivityLifecycleCallbacks(callbacks)
            val name="memopousse-04b2-proposals-$unique.json"
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                click(R.string.ai_actions);click(R.string.ai_verify);click(R.string.ai_verify)
                waitFor { runBlocking { withContext(Dispatchers.IO) { api.analysis(auth,capture).results.single().verification } }=="user_verified" }
                click(R.string.proposal_generate);screenshot("consent");click(R.string.proposal_confirm)
                waitFor { runBlocking { source.proposals().drafts(id).first().size }==2 }
                scenario.recreate()
                val first=source.proposals().drafts(id).first().first()
                val fieldText=first.question
                control(fieldText)
                val field=visible().first { it.isEditable&&it.text?.toString()?.contains(fieldText)==true }
                val changed="Question corrigée : $fieldText"
                click(field)
                check(visible().first { it.isEditable&&it.text?.toString()?.contains(fieldText)==true }.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,changed) }))
                screenshot("keyboard-130")
                instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
                click(R.string.proposal_save)
                waitFor { runBlocking { source.proposals().draft(first.id)!!.question }==changed }
                scenario.recreate()
                click(R.string.proposal_accept)
                waitFor { runBlocking { source.reviews().count("").first() }==1 }
                assertEquals(changed,source.reviews().candidates(false).single().question)
                assertTrue(source.proposals().provenance(source.reviews().candidates(false).single().id)!!.humanModified)
                click(R.string.proposal_reject)
                waitFor { runBlocking { source.proposals().drafts(id).first().count { it.decision=="REJECTED" } }==1 }
                assertEquals(1,source.reviews().count("").first());screenshot("decisions-light-130")
                instrumentation.runOnMainSync { dark=true }
                screenshot("decisions-dark-130")
                instrumentation.runOnMainSync { phase="review" }
                click(control(changed))
                control(app.getString(R.string.proposal_card_origin));screenshot("card-provenance-dark-130")
                click(R.string.review_all_cards)
                click(R.string.review_start)
                control(app.getString(R.string.review_reveal))
                assertNull(find(source.reviews().candidates(false).single().answer))
                screenshot("question-hidden-130")
                click(R.string.review_reveal)
                control(source.reviews().candidates(false).single().answer)
                screenshot("answer-revealed-130")
                click(R.string.review_good)
                waitFor { runBlocking { source.reviews().statistics(0,Long.MAX_VALUE).first().events }==1 }
                instrumentation.runOnMainSync { phase="export" }
                click(R.string.backup_prepare);waitFor { backup.get().state.value.counts!=null&&!backup.get().state.value.busy }
                click(R.string.backup_export);waitFor { visible().any { it.isEditable } }
                check(visible().first { it.isEditable }.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,name) }))
                click(visible().first { it.text?.toString()?.lowercase() in setOf("save","enregistrer") },false)
                waitFor { backup.get().state.value.result=="EXPORTED" }
                uri=android.net.Uri.parse(backup.get().state.value.documentUri)
                app.contentResolver.takePersistableUriPermission(uri!!,android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                val archived=app.contentResolver.openInputStream(uri!!)!!.use(BackupFormat::read)
                assertEquals(2,archived.payload.formatVersion);assertEquals(1,archived.payload.provenance.size);assertEquals(1,archived.payload.cards.size)
                instrumentation.runOnMainSync { phase="restore" }
                click(R.string.backup_open);picker(name);waitFor { backup.get().state.value.preview!=null }
                assertEquals(0,BackupRepository(target).snapshot().counts.total)
                click(R.string.backup_restore);click(R.string.backup_restore)
                waitFor { backup.get().state.value.result=="RESTORED" }
                assertEquals(BackupFormat.payloadHash(BackupRepository(source).snapshot()),BackupFormat.payloadHash(BackupRepository(target).snapshot()))
                click(R.string.backup_open);picker(name);waitFor { backup.get().state.value.preview!=null }
                assertEquals(0,backup.get().state.value.preview!!.newObjects)
                click(R.string.backup_restore);click(R.string.backup_restore);waitFor { backup.get().state.value.result=="RESTORED" }
                assertEquals(1,target.reviews().statistics(0,Long.MAX_VALUE).first().events)
                assertEquals("LOCAL_ONLY",target.captures().find(id)!!.syncState);assertTrue(target.captures().operations().isEmpty())
                screenshot("restored-provenance")
                // Deterministic UI states on the same synthetic source; no additional generation.
                val request=source.proposals().requests(id).single()
                val completed=withContext(Dispatchers.IO) { api.cardRequest(auth,capture,request.id) }
                val provider=withContext(Dispatchers.IO) { api.cardProvider(auth) }
                auditResults=withContext(Dispatchers.IO) { api.analysis(auth,capture).results }
                var responseState="QUEUED"
                var unavailable=false
                auditRemote=object:ProposalRemote {
                    override suspend fun configuration()=provider
                    override suspend fun epoch()=cfg.epoch
                    override suspend fun request(local:LocalCardRequest):ProposalBatch=error("No audit generation permitted")
                    override suspend fun requests(resultId:String)=listOf(status(request.id))
                    override suspend fun status(id:String):ProposalBatch {
                        if(unavailable)throw AiProblem(AiFailure.UNREACHABLE)
                        return completed.copy(state=responseState,proposals=emptyList())
                    }
                }
                source.proposals().updateRequest(request.copy(state="QUEUED"))
                instrumentation.runOnMainSync { phase="audit" }
                control(app.getString(R.string.proposal_waiting));screenshot("pending-dark-130")
                responseState="STALE";instrumentation.runOnMainSync { auditModel.get().refresh() }
                control(app.getString(R.string.proposal_stale));screenshot("stale-dark-130")
                unavailable=true;instrumentation.runOnMainSync { auditModel.get().refresh() }
                control(app.getString(R.string.proposal_error));screenshot("error-dark-130")
                assertEquals(1,source.reviews().count("").first())
                assertEquals(1,source.reviews().statistics(0,Long.MAX_VALUE).first().events)
            }
        } finally {
            app.unregisterActivityLifecycleCallbacks(callbacks)
            try { uri?.let { android.provider.DocumentsContract.deleteDocument(app.contentResolver,it) } } finally {
                source.close();target.close();app.deleteDatabase(sourceName);app.deleteDatabase(targetName)
                scope.coroutineContext[Job]?.children?.toList()?.forEach { it.join() };scope.cancel();tokenFile.delete()
            }
        }
    }
}
