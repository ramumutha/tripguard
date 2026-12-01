package com.spenmer.tripguard.domain

object WorkspacePolicy {
    fun validVehicle(name:String,registration:String)=name.trim().length in 1..80&&registration.trim().length<=24
    fun validTrip(vehicle:String,origin:String,destination:String,stops:List<String>)=
        AccountSyncPolicy.validId(vehicle)&&origin.trim().length in 1..200&&destination.trim().length in 1..200&&
        !origin.trim().equals(destination.trim(),ignoreCase=true)&&stops.size<=3&&stops.all{it.trim().length in 1..200}
    fun transitions(state:String,anotherActive:Boolean):List<String> = when(state){
        "PLANNED"->if(anotherActive)listOf("CANCELLED") else listOf("ACTIVE","CANCELLED")
        "ACTIVE"->listOf("COMPLETED")
        else->emptyList()
    }
}
