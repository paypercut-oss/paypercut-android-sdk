package com.paypercut.checkout.paymentsheet

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BillingStringsTranslatedTest {

    private val billingKeys = listOf(
        "ppc_billing_header", "ppc_billing_country", "ppc_billing_line1", "ppc_billing_line2",
        "ppc_billing_city", "ppc_billing_postal_code", "ppc_billing_field_required", "ppc_billing_incomplete",
    )

    @Test fun `every locale translates the billing form`() {
        val localeDirs = File("src/main/res").listFiles { file -> file.name.startsWith("values-") && File(file, "strings.xml").exists() }!!
        assertTrue("no locale folders found", localeDirs.size >= 17)
        localeDirs.forEach { dir ->
            val xml = File(dir, "strings.xml").readText()
            billingKeys.forEach { key -> assertTrue("${dir.name} has no $key", xml.contains("name=\"$key\"")) }
        }
    }
}
