package com.devlyon.oaflix

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateDeferralPolicyTest {
    @Test fun fewerThanThreePostponementsRemainOptional() {
        assertFalse(UpdateDeferralPolicy.requiresMandatoryUpdate(0, "1.3.50", "1.3.51"))
        assertFalse(UpdateDeferralPolicy.requiresMandatoryUpdate(1, "1.3.50", "1.3.51"))
        assertFalse(UpdateDeferralPolicy.requiresMandatoryUpdate(2, "1.3.50", "1.3.51"))
    }

    @Test fun thirdPostponementDoesNotForceSameDeferredVersion() {
        assertFalse(UpdateDeferralPolicy.requiresMandatoryUpdate(3, "1.3.51", "1.3.51"))
    }

    @Test fun nextDifferentVersionBecomesMandatoryAfterThreePostponements() {
        assertTrue(UpdateDeferralPolicy.requiresMandatoryUpdate(3, "1.3.51", "1.3.52"))
    }

    @Test fun missingDeferredVersionNeverForcesUpdate() {
        assertFalse(UpdateDeferralPolicy.requiresMandatoryUpdate(5, null, "1.3.52"))
        assertFalse(UpdateDeferralPolicy.requiresMandatoryUpdate(5, "", "1.3.52"))
    }
}
