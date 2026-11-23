package com.nikodindon.memopousse

import com.nikodindon.memopousse.data.*
import com.nikodindon.memopousse.review.*
import com.nikodindon.memopousse.review.daily.*
import com.nikodindon.memopousse.review.scheduling.*
import com.nikodindon.memopousse.proposals.*
import java.util.UUID

/** Synthetic selection fixtures: valid positive memory values and exact current-event cursors.
 * They test calendar/query policy, not re-qualify the FSRS equations. */
internal object DailyFixtures {
    private val fingerprint by lazy { com.nikodindon.memopousse.domain.fsrs.Fsrs().fingerprint }
    const val AT=1795435200000L
    fun id()=UUID.randomUUID().toString()
    fun stable(n:Int)="00000000-0000-0000-0000-${n.toString().padStart(12,'0')}"
    suspend fun card(db:CaptureDatabase,phase:String="NEW",due:Long=AT,created:Long=1000,id:String=id(),source:String=id(),origin:String="MANUAL",question:String="Question synthétique $id ?",answer:String="Trois."):String {
        val text="Source synthétique 🌱 日本 Les poulpes ont trois cœurs."
        if(db.captures().find(source)==null) db.captures().insert(RawCapture(source,text,1000))
        val card=ReviewCard(id,source,question,answer,created,created,origin=origin)
        db.reviews().insertCard(card)
        if(origin!="MANUAL") {
            val proposal=DailyFixtures.id()
            db.proposals().insertProvenance(CardProvenance(id,proposal,DailyFixtures.id(),DailyFixtures.id(),1,1,ProposalRules.hash(text),"b".repeat(64),DailyFixtures.id(),DailyFixtures.id(),
                "c".repeat(64),"d".repeat(64),"synthetic-model","memopousse-cards-1",1,text,0,text.codePointCount(0,text.length),
                acceptedAt=created,humanModified=origin=="AI_EDITED"))
        }
        if(phase=="NEW") db.schedules().insert(ReviewSchedule(id,1,fingerprint=fingerprint))
        else {
            val session=DailyFixtures.id();val event=DailyFixtures.id();val last=(due-86400000L).coerceAtLeast(1000)
            db.reviews().insertSession(ReviewSession(session,last,"COMPLETE",last))
            db.reviews().insertSteps(listOf(ReviewStep(event,session,id,0,1,true,"GRADED")))
            val sequence=db.reviews().nextSequence()
            db.reviews().insertEvent(ReviewEvent(event,id,session,1,last,sequence,3,card.question,card.answer))
            db.schedules().insert(ReviewSchedule(id,1,fingerprint=fingerprint,phase=phase,step=when(phase){"LEARNING"->1;"RELEARNING"->0;else->null},
                stability=2.3065,difficulty=3.0,lastReview=last,due=due,lastSequence=sequence,lastEventId=event))
        }
        return id
    }
    suspend fun realGrade(db:CaptureDatabase,cardId:String,at:Long,rating:Int) {
        val card=requireNotNull(db.reviews().card(cardId));val session=id();val step=id()
        db.reviews().insertSession(ReviewSession(session,at))
        db.reviews().insertSteps(listOf(ReviewStep(step,session,cardId,0,card.revision)))
        val reviews=ReviewRepository(db){at};reviews.reveal(step);reviews.grade(step,rating)
    }

}
