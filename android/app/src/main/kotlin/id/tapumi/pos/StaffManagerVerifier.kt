package id.tapumi.pos

import id.tapumi.pos.db.StaffDao
import id.tapumi.pos.order.RegisterPolicy
import id.tapumi.pos.register.Approver
import id.tapumi.pos.register.ManagerVerifier
import id.tapumi.pos.staff.StaffLogin
import kotlinx.coroutines.flow.first

/** Manager PIN override checked offline with the same hashes and lockout as staff sign-in. */
class StaffManagerVerifier(
    private val staff: StaffDao,
    private val login: StaffLogin
) : ManagerVerifier {
    override suspend fun approvers(): List<Approver> =
        staff.observe().first().filter { RegisterPolicy.isManager(it.role) && it.pinHash != null }.map { Approver(it.id, it.name) }

    override suspend fun verify(
        staffId: String,
        pin: String
    ): ManagerVerifier.Verdict =
        when (val r = login.signIn(staffId, pin)) {
            is StaffLogin.PinResult.SignedIn ->
                if (RegisterPolicy.isManager(r.staff.role)) ManagerVerifier.Verdict.Approved else ManagerVerifier.Verdict.NotManager
            is StaffLogin.PinResult.Wrong -> ManagerVerifier.Verdict.Wrong(r.attemptsLeft)
            is StaffLogin.PinResult.Locked -> ManagerVerifier.Verdict.Locked
            StaffLogin.PinResult.Unavailable -> ManagerVerifier.Verdict.NotManager
        }
}
