package app.kholo.reader.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class SmartNameTest {
    @Test
    fun `id cards get their name and never a number`() {
        val aadhaar = "भारत सरकार\nGovernment of India\nRavi Kumar\n1234 5678 9012\nमेरा आधार, मेरी पहचान"
        assertEquals("Aadhaar card", docName(aadhaar))
        val pan = "INCOME TAX DEPARTMENT\nPermanent Account Number Card\nABCDE1234F"
        assertEquals("PAN card", docName(pan))
        assertFalse(docName(aadhaar).orEmpty().any(Char::isDigit))
    }

    @Test
    fun `a form that only mentions aadhaar is not an aadhaar card`() {
        assertNull(docName("Application form\nAadhaar number: ____\nSignature"))
    }

    @Test
    fun `a pan number alone still means a pan card`() {
        assertEquals("PAN card", docName("Name RAVI KUMAR\nABCDE1234F\nSignature"))
    }

    @Test
    fun `bills get the month from the first real date`() {
        val bill = "UP Power Corporation\nElectricity Bill\nBill date: 07/11/2026\nUnits consumed 212"
        assertEquals("Electricity bill Nov 2026", docName(bill))
        assertEquals("Invoice Mar 2026", docName("TAX INVOICE\nDate: 31 March 2026"))
        assertEquals("Receipt", docName("Payment receipt\nThank you"))
    }

    @Test
    fun `impossible dates are skipped`() {
        assertEquals("Oct 2026", monthYear("due 45/13/2026 paid 02-10-2026"))
        assertNull(monthYear("phone 98-76-5432"))
    }

    @Test
    fun `unknown text keeps the old name`() {
        assertNull(docName("Dear Ravi, see you on Sunday."))
    }
}
