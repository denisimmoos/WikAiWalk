package app.wikaiwalk.core.usage

class FakeAllowance(override var limit: Long = Long.MAX_VALUE, override var isOn: Boolean = true) : Allowance {
    val alerts = mutableListOf<AlertKind>()
    override fun onCosts() { alerts += AlertKind.Costs }
    override fun onBudgetReached() { alerts += AlertKind.BudgetReached }
}
