package com.spenmer.tripguard.domain

/** Local use never establishes a verified cloud account. */
object OfflineReleasePolicy {
    fun localAllowed(accepted:Boolean,stage:AccountStage)=accepted&&stage==AccountStage.SIGNED_OUT
    fun experimentalAllowed(debug:Boolean)=debug
}
data class PreparationAdvice(val code:String,val message:String)
object JourneyPreparationRules {
    const val VERSION="v1"
    fun advise(distance:String,terrain:String,kind:String,propulsion:String,insurance:String,puc:String,fitness:String,today:java.time.LocalDate):List<PreparationAdvice> = buildList {
        fun addAdvice(code:String,message:String){add(PreparationAdvice(code,message))}
        addAdvice("CHECKS","Review tyres, brakes, lights and manufacturer guidance before departure.")
        val km=distance.toIntOrNull()?.takeIf{it>0}
        if(km==null)addAdvice("DISTANCE","Enter an estimated distance to tailor preparation. No route distance has been calculated.")
        else if(km>=200)addAdvice("REST","Plan regular rest breaks and avoid driving when fatigued.")
        if(terrain.equals("Hills / ghats",true)||terrain.equals("Mixed",true))addAdvice("TERRAIN","Review braking, tyre condition and manufacturer guidance for gradients; avoid riding or driving beyond your experience.")
        if(kind.contains("MOTORCYCLE",true)||kind.contains("BIKE",true)||kind.contains("TWO_WHEEL",true))addAdvice("RIDER","Prepare appropriate protective equipment and check weather before departure.")
        if(propulsion.equals("EV",true)||propulsion.contains("ELECTRIC",true))addAdvice("CHARGING","Plan compatible charging stops and confirm availability separately.")
        else addAdvice("ENERGY","Plan fuel or energy stops appropriate to your vehicle.")
        for((label,date) in listOf("Insurance" to insurance,"PUC" to puc,"Fitness" to fitness)){
            val state=VehicleReminderPolicy.evaluate(date,today).state
            when(state){
                ReminderState.DUE_SOON,ReminderState.DUE_TODAY,ReminderState.OVERDUE->addAdvice(label.uppercase(),"Review "+label.lowercase()+" date before departure; confirm applicable requirements.")
                ReminderState.NOT_RECORDED,ReminderState.INVALID->if(label=="Insurance")addAdvice("INSURANCE","Insurance date missing or invalid; confirm coverage independently.")
                else->Unit
            }
        }
        addAdvice("OFFLINE","Save itinerary and emergency contacts; arrange navigation separately before leaving coverage.")
    }
}
