package com.spenmer.tripguard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import com.spenmer.tripguard.domain.AccountStage
import com.spenmer.tripguard.domain.AccountAccessPolicy
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal interface AccountGateway {
    suspend fun exchange(provider:String,proof:String):IdentitySession
    suspend fun profile(session:IdentitySession):VerifiedProfile
    suspend fun completeProfile(session:IdentitySession,name:String):VerifiedProfile
    suspend fun logout(session:IdentitySession)
}
internal class AccountController(private val gateway:AccountGateway?,private val clock:()->Long={System.currentTimeMillis()/1000}):ViewModel(){
    var stage by mutableStateOf(AccountStage.SIGNED_OUT);private set
    var profile by mutableStateOf<VerifiedProfile?>(null);private set
    var notice by mutableStateOf<String?>(null);private set
    var busy by mutableStateOf(false);private set
    private var session:IdentitySession?=null
    private var acceptedWall=0L
    private var deadlineElapsed=0L
    private fun timeValid(active:IdentitySession):Boolean = clock()>=acceptedWall&&clock()<active.expiresAt&&android.os.SystemClock.elapsedRealtime()<deadlineElapsed
    private var operation:Job?=null
    private var expiry:Job?=null
    val configured get()=gateway!=null
    fun syncLease():SyncLease?{
        val active=session?:return null
        val owner=profile?.id?:return null
        if(!timeValid(active))return null
        if(!com.spenmer.tripguard.domain.OfflineAccountAccessPolicy.allowed(owner,profile?.id,stage==AccountStage.VERIFIED,active.expiresAt,clock())||!com.spenmer.tripguard.domain.IdentityTransportPolicy.validSession(active.token,active.expiresAt,clock()))return null
        return SyncLease(owner,active)
    }
    private fun clear(){
        expiry?.cancel();expiry=null;session=null;acceptedWall=0;deadlineElapsed=0;profile=null;stage=AccountStage.SIGNED_OUT;busy=false
    }
    private fun accept(value:VerifiedProfile,current:IdentitySession){
        val next=AccountAccessPolicy.stage(value.id,value.name,value.onboardingRequired,current.expiresAt,clock())
        if(next!=AccountStage.ONBOARDING&&next!=AccountStage.VERIFIED)throw IdentityFailure(502)
        if(profile!=null&&profile?.id!=value.id)throw IdentityFailure(401)
        profile=value;stage=next
        expiry?.cancel()
        expiry=viewModelScope.launch{
            while(timeValid(current))delay(1000)
            operation?.cancel();clear();notice="Session expired. Sign in again."
        }
    }
    private fun failure(error:Exception){
        clear()
        notice=if(error is IdentityFailure&&error.status==429)"Too many attempts. Try again later." else "Account verification unavailable. Sign in again."
    }
    fun signIn(provider:String,proof:String){
        val api=gateway?:run{notice="Sign-in provider is not configured.";return}
        if(busy||stage!=AccountStage.SIGNED_OUT)return
        notice=null;busy=true;stage=AccountStage.VERIFYING
        operation=viewModelScope.launch{
            try{
                val current=api.exchange(provider,proof)
                val now=clock()
                if(!com.spenmer.tripguard.domain.IdentityTransportPolicy.validSession(current.token,current.expiresAt,now))throw IdentityFailure(401)
                acceptedWall=now;deadlineElapsed=android.os.SystemClock.elapsedRealtime()+(current.expiresAt-now)*1000
                session=current
                accept(api.profile(current),current)
                busy=false
            }catch(e:CancellationException){throw e}catch(e:Exception){failure(e)}
        }
    }
    fun complete(name:String,accepted:Boolean){
        val api=gateway?:return
        val current=session?:return
        if(busy||stage!=AccountStage.ONBOARDING||!AccountAccessPolicy.consentAllowed(name,accepted))return
        busy=true;notice=null
        operation=viewModelScope.launch{
            try{accept(api.completeProfile(current,name.trim()),current);busy=false}
            catch(e:CancellationException){throw e}catch(e:Exception){failure(e)}
        }
    }
    fun logout(){
        val current=session
        val api=gateway
        operation?.cancel();clear();notice=null
        if(current!=null&&api!=null){
            busy=true
            operation=viewModelScope.launch{
                try{api.logout(current)}
                catch(e:CancellationException){throw e}
                catch(_:Exception){notice="Signed out locally. Server revocation could not be confirmed."}
                finally{busy=false}
            }
        }
    }
    fun accountErased(lease:SyncLease){
        val current=syncLease()?:return
        if(current.owner!=lease.owner||current.session!==lease.session)return
        operation?.cancel();clear();notice="Server account deleted. Sign in again to create a new account."
    }
    fun recheck(){
        val current=session?:return
        if(!timeValid(current)){operation?.cancel();clear();notice="Session expired. Sign in again."}
    }
}
