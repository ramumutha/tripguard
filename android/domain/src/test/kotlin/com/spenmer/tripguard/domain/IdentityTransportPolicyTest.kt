package com.spenmer.tripguard.domain

import org.junit.Assert.*
import org.junit.Test

class IdentityTransportPolicyTest {
    @Test fun exactEndpoint(){assertEquals("https://example.invalid/api/v2/identity/profile",IdentityTransportPolicy.endpoint("https://example.invalid","profile").toString())}
    @Test fun rejectsHttp(){assertThrows(IllegalArgumentException::class.java){IdentityTransportPolicy.endpoint("http://example.invalid","profile")}}
    @Test fun rejectsCredentials(){assertThrows(IllegalArgumentException::class.java){IdentityTransportPolicy.endpoint("https://user@example.invalid","profile")}}
    @Test fun rejectsQuery(){assertThrows(IllegalArgumentException::class.java){IdentityTransportPolicy.endpoint("https://example.invalid?next=x","profile")}}
    @Test fun rejectsPath(){assertThrows(IllegalArgumentException::class.java){IdentityTransportPolicy.endpoint("https://example.invalid/other","profile")}}
    @Test fun rejectsOperation(){assertThrows(IllegalArgumentException::class.java){IdentityTransportPolicy.endpoint("https://example.invalid","../other")}}
    @Test fun validatesLifetime(){assertTrue(IdentityTransportPolicy.validSession("a".repeat(43),1900,1000));assertFalse(IdentityTransportPolicy.validSession("a".repeat(43),1901,1000))}
    @Test fun rejectsExpiredAndMalformed(){assertFalse(IdentityTransportPolicy.validSession("a".repeat(43),1000,1000));assertFalse(IdentityTransportPolicy.validSession("bad token",1100,1000))}
}
