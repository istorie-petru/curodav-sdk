package org.curodav.purse

import java.time.LocalDate
import java.time.YearMonth
import org.curodav.purse.data.Amounts
import org.curodav.purse.data.Kept
import org.curodav.purse.data.Ledger
import org.curodav.purse.data.Op
import org.curodav.sdk.Money
import org.curodav.sdk.MoneyAccount
import org.curodav.sdk.MoneyOverview
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LedgerTest {
    private val accounts = listOf(MoneyAccount("bank", currency = "RON", balance = 10_000), MoneyAccount("save", type = "savings", currency = "RON", balance = 50_000),
        MoneyAccount("eur", currency = "EUR", balance = 100))
    private fun spend(uid: String, amount: Long, date: String = "2026-12-03", account: String = "bank", vararg tags: String) =
        Money(uid, date, account_uid = account, type = "expense", amount = amount, tags = tags.toList())
    private fun kept(vararg items: Money) = Kept(MoneyOverview(accounts = accounts), items.toList())

    @Test fun `waiting changes move balances once, and refused ones not at all`() {
        val base = kept(spend("a", 1_000))
        val ops = listOf(Op("1", Op.Kind.Add, spend("b", 500)), Op("2", Op.Kind.Change, spend("a", 1_500)), Op("3", Op.Kind.Add, spend("c", 9_999), problem = "no"),
            Op("4", Op.Kind.Add, Money("t", "2026-12-03", account_uid = "bank", to_account_uid = "save", type = "transfer", amount = 200)))
        assertEquals(listOf(10_000L - 500 - 500 - 200, 50_200L, 100L), Ledger.accounts(base, ops).map { it.balance })
        assertEquals(10_000L + 1_000, Ledger.accounts(base, listOf(Op("5", Op.Kind.Delete, spend("a", 1_000)))).first().balance)
    }

    @Test fun `adding, changing and deleting before anything is sent leaves nothing`() {
        val ops = listOf(Op("1", Op.Kind.Add, spend("b", 5)), Op("2", Op.Kind.Change, spend("b", 6)), Op("3", Op.Kind.Delete, spend("b", 6)))
        assertEquals(emptyList<Money>(), Ledger.items(emptyList(), ops))
    }

    @Test fun `transfers are neither spending nor income, and currencies stay apart`() {
        val items = listOf(spend("a", 100), spend("e", 7, account = "eur"), Money("i", "2026-12-01", account_uid = "bank", type = "income", amount = 900),
            Money("t", "2026-12-02", account_uid = "bank", to_account_uid = "save", type = "transfer", amount = 300))
        val month = Ledger.month(items, accounts, YearMonth.of(2026, 12))
        assertEquals(Ledger.Totals(100, 900), month["RON"]); assertEquals(Ledger.Totals(7, 0), month["EUR"])
    }

    @Test fun `a transaction counts under its first tag only`() {
        val items = listOf(spend("a", 100, tags = arrayOf("food", "home")), spend("b", 40))
        assertEquals(listOf("food" to 100L, "Untagged" to 40L), Ledger.byTag(items, accounts, "RON", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)))
    }

    @Test fun `runway only while more goes out than comes in`() {
        val months = listOf(YearMonth.of(2026, 11), YearMonth.of(2026, 12))
        val spent = listOf(spend("a", 20_000, "2026-11-04"), spend("b", 20_000, "2026-12-04"))
        assertEquals(3.0, Ledger.runway(spent, accounts, "RON", months)!!, 0.01)
        assertNull(Ledger.runway(spent + Money("i", "2026-12-01", account_uid = "bank", type = "income", amount = 90_000), accounts, "RON", months))
    }

    @Test fun `the keypad keeps a sensible amount`() {
        assertEquals("42.50", "42.509".fold("") { t, c -> Amounts.key(t, c) })
        assertEquals(4250L, Amounts.minor("42.5")); assertEquals(50L, Amounts.minor("0.5")); assertEquals("0.", Amounts.key("", '.')); assertEquals("7", Amounts.key("0", '7'))
        assertEquals("-1,234.05", Amounts.text(-123405)); assertEquals("12", Amounts.typed(1200)); assertEquals("0.05", Amounts.typed(5))
    }
}
