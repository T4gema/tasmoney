package app.budgetmensile

import android.app.Application
import android.content.res.Configuration
import app.budgetmensile.ui.BudgetState

class BudgetApp : Application() {
    val repository by lazy { BudgetRepository(createDatabase(createAndroidDriver(this))) }
    val platform by lazy { AndroidPlatform(this) }
    val state by lazy { BudgetState(repository, platform) }

    /** La lingua può cambiare mentre l'app è in background o si vede solo il widget. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        state.refresh()
        BudgetWidget.refresh(this)
    }
}
