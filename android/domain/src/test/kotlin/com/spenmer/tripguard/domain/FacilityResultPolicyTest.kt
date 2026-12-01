package com.spenmer.tripguard.domain
import org.junit.Assert.*
import org.junit.Test
class FacilityResultPolicyTest {
    private val item=NearbyFacility("fixture","Fixture station",RouteFacility.FUEL,12.0,77.0,111)
    private val result=FacilityResults("fixture",1000,901000,listOf(item))
    private fun valid(value:FacilityResults=result,now:Long=2000)=FacilityResultPolicy.valid(value,RouteFacility.FUEL,5000,now)
    @Test fun validFacility(){assertTrue(valid())}
    @Test fun expiry(){assertFalse(valid(now=901000))}
    @Test fun duplicate(){assertFalse(valid(result.copy(items=listOf(item,item))))}
    @Test fun wrongCategory(){assertFalse(valid(result.copy(items=listOf(item.copy(category=RouteFacility.GARAGE)))))}
    @Test fun outsideRadius(){assertFalse(valid(result.copy(items=listOf(item.copy(straightLineMetres=5001)))))}
    @Test fun invalidCoordinate(){assertFalse(valid(result.copy(items=listOf(item.copy(latitude=Double.NaN)))))}
    @Test fun emptyResults(){assertTrue(valid(result.copy(items=emptyList())))}
    @Test fun restCategoryContract(){assertEquals("REST",FacilityResultPolicy.categoryCode(RouteFacility.REST_AREA))}
}
