package com.spenmer.tripguard.domain
import org.junit.Assert.*
import org.junit.Test
class NavigationFixPolicyTest {
    private val fix=GeoFix(12.9,77.5,20.0,1000)
    @Test fun acceptsFreshAccurateFix(){assertTrue(NavigationFixPolicy.usable(fix,61000))}
    @Test fun rejectsStaleOrFutureFix(){assertFalse(NavigationFixPolicy.usable(fix,61001));assertFalse(NavigationFixPolicy.usable(fix,999))}
    @Test fun rejectsInvalidCoordinates(){assertFalse(NavigationFixPolicy.usable(fix.copy(latitude=91.0),1000));assertFalse(NavigationFixPolicy.usable(fix.copy(longitude=Double.NaN),1000))}
    @Test fun rejectsUnknownOrPoorAccuracy(){assertFalse(NavigationFixPolicy.usable(fix.copy(accuracyMetres=Double.NaN),1000));assertFalse(NavigationFixPolicy.usable(fix.copy(accuracyMetres=101.0),1000))}
    @Test fun nearbyLinkOnlyForUsableFix(){assertNotNull(GoogleMapHandoff.nearby(RouteFacility.GARAGE,fix,1000));assertNull(GoogleMapHandoff.nearby(RouteFacility.GARAGE,fix,61001))}
    @Test fun providerRetainsDirectionsContract(){assertEquals(RouteLinks.directions("A","B",emptyList(),false),GoogleMapHandoff.directions("A","B",emptyList(),false))}
}
