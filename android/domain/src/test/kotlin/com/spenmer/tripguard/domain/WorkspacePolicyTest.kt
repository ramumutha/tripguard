package com.spenmer.tripguard.domain
import org.junit.Assert.*
import org.junit.Test
class WorkspacePolicyTest {
    private val id="a".repeat(32)
    @Test fun vehicleNameRequired(){assertFalse(WorkspacePolicy.validVehicle(" ",""))}
    @Test fun vehicleValid(){assertTrue(WorkspacePolicy.validVehicle("Fixture","AB12"))}
    @Test fun registrationBound(){assertFalse(WorkspacePolicy.validVehicle("Fixture","a".repeat(25)))}
    @Test fun tripValid(){assertTrue(WorkspacePolicy.validTrip(id,"A","B",listOf("C")))}
    @Test fun ownerVehicleIdRequired(){assertFalse(WorkspacePolicy.validTrip("local","A","B",emptyList()))}
    @Test fun distinctEndpoints(){assertFalse(WorkspacePolicy.validTrip(id," A ","a",emptyList()))}
    @Test fun stopLimit(){assertFalse(WorkspacePolicy.validTrip(id,"A","B",listOf("C","D","E","F")))}
    @Test fun activeTripGate(){assertEquals(listOf("CANCELLED"),WorkspacePolicy.transitions("PLANNED",true))}
    @Test fun startAndCancel(){assertEquals(listOf("ACTIVE","CANCELLED"),WorkspacePolicy.transitions("PLANNED",false))}
    @Test fun completedImmutable(){assertTrue(WorkspacePolicy.transitions("COMPLETED",false).isEmpty())}
    @Test fun activeCompletes(){assertEquals(listOf("COMPLETED"),WorkspacePolicy.transitions("ACTIVE",false))}
}
