package app.budgetmensile

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import app.budgetmensile.db.BudgetDatabase
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.android.AndroidSqliteDriver

fun createAndroidDriver(context: Context): SqlDriver = AndroidSqliteDriver(
    schema = BudgetDatabase.Schema,
    context = context.applicationContext,
    name = "budget.db",
    callback = object : AndroidSqliteDriver.Callback(BudgetDatabase.Schema) {
        override fun onConfigure(db: SupportSQLiteDatabase) {
            super.onConfigure(db)
            db.setForeignKeyConstraintsEnabled(true)
        }
    },
)
