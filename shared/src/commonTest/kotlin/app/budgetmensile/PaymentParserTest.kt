package app.budgetmensile

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.datetime.LocalDate

/** Frasi inventate sul modello di quelle comuni: i formati veri cambiano da banca a banca. */
class PaymentParserTest {
    private val it = PaymentParser(MoneyFormat("€"), "EUR")
    private val us = PaymentParser(MoneyFormat("$", decimal = '.', group = ',', symbolFirst = true), "USD")
    private val today = LocalDate(2026, 12, 17)

    private fun ok(cents: Long, merchant: String, title: String, text: String, parser: PaymentParser = it) =
        assertEquals(Payment(cents, merchant), parser.notification(title, text, "Banca"), "$title | $text")
    private fun no(title: String, text: String) = assertNull(it.notification(title, text, "Banca"), "$title | $text")

    @Test fun italianPayments() {
        ok(1832, "Esselunga", "Pagamento effettuato", "Hai speso 18,32 € presso ESSELUNGA con la carta **1234")
        ok(1832, "Esselunga", "Banca", "Pagamento di €18,32 presso ESSELUNGA il 04/07 alle 12:30")
        ok(123456, "Ikea", "Banca", "Acquisto di EUR 1.234,56 presso Ikea. Saldo disponibile 300,00 €")
        ok(500, "Bar Sport", "Addebito carta", "Saldo: 900,00 €. Addebito di 5 euro a favore di Bar Sport")
        ok(5000, "", "Prelievo", "Prelievo di 50 € eseguito")
        ok(1250, "Mario Rossi", "Banca", "Hai inviato 12,50 € a Mario Rossi")
    }

    @Test fun walletPutsTheShopInTheTitle() {
        ok(1832, "Esselunga", "ESSELUNGA", "18,32 € con Mastercard ••1234")
        ok(1832, "Whole Foods", "Whole Foods", "$18.32 with Visa ••1234", us)
        ok(260, "Auditorium Caffè", "Auditorium Caffè", "-2,60 €")
    }

    @Test fun englishPayments() {
        ok(123456, "Best Buy", "Card payment", "You paid $1,234.56 at Best Buy on Jul 4", us)
        ok(-50000, "Acme Inc", "Money in", "You received $500 from Acme Inc", us)
    }

    @Test fun symbolIsKnownEvenWhenThePhoneWritesTheCode() =
        ok(740, "Corner Cafe", "Card payment", "You paid $7.40 at Corner Cafe", PaymentParser(MoneyFormat("USD"), "USD"))

    @Test fun incomeAndRefundsAreNegative() {
        ok(-200000, "Azienda Srl", "Bonifico ricevuto", "Hai ricevuto 2.000,00 € da Azienda Srl")
        ok(-1500, "Zalando", "Banca", "Rimborso di 15,00 € da Zalando")
        ok(-200000, "", "Accredito stipendio", "+2.000,00 € sul tuo conto")
    }

    @Test fun spendingIsNotMistakenForIncome() {
        ok(1832, "Esselunga", "Banca", "Hai speso 18,32 € presso Esselunga. Scarica la ricevuta")
        ok(1832, "Esselunga", "Ricevuta", "Pagamento di 18,32 € presso Esselunga")
        ok(4500, "Q8", "Banca", "Addebito di 45,00 € presso Q8. Il cashback sarà accreditato a gennaio")
        ok(2000, "", "Banca", "Abbiamo ricevuto il tuo pagamento di 20,00 €")
        ok(-2000, "Mario Rossi", "Banca", "Hai ricevuto 20,00 € da Mario Rossi per acquisto regalo")
        ok(-1500, "", "Banca", "Storno acquisto 15,00 €")
    }

    @Test fun aMissedMinusIsStillAnExpense() = assertEquals(
        listOf(Payment(1250, "Pizzeria"), Payment(4000, "Benzina"), Payment(-2500, "Mario Rossi")),
        it.screenshot(
            listOf(
                box("Pizzeria", 50, 300), box("-12,50", 800, 300), box("Benzina", 50, 600), box("40,00", 800, 600),
                box("Mario Rossi", 50, 900), box("+25,00", 800, 900),
            ),
            today,
        ),
    )

    @Test fun whatIsNotAPaymentIsIgnored() {
        no("Offerta", "Solo oggi paghi 19,99 € invece di 40 €, sconto del 50%")
        no("Pagamento rifiutato", "Il pagamento di 18,32 € presso Esselunga è stato rifiutato")
        no("Conferma", "Autorizza il pagamento di 18,32 € presso Amazon")
        no("Banca", "Il tuo codice è 123456 per il pagamento di 20 €")
        no("Saldo", "Il tuo saldo è 1.200,00 €")
        no("Marta", "Ci vediamo alle 18, portami 20 €")
        no("Banca", "Hai un nuovo documento")
        no("Banca", "Pagamento di 20 $ presso Amazon")
        no("3 rate senza interessi", "Hai pagato 90 €? Dividi in 3 rate")
    }

    private fun box(text: String, left: Int, top: Int) = TextBox(text, left, top, left + text.length * 20, top + 40)

    @Test fun screenshotWithDateUnderEachShop() = assertEquals(
        listOf(
            Payment(1832, "Esselunga", LocalDate(2026, 7, 4)),
            Payment(260, "Auditorium Cafe'", LocalDate(2026, 7, 4)),
            Payment(800, "Ravioli Golosi", LocalDate(2026, 7, 3)),
        ),
        it.screenshot(
            listOf(
                box("Transazioni recenti", 50, 20),
                box("ESSELUNGA", 50, 200), box("18,32 €", 800, 220), box("4 lug", 50, 250),
                box("AUDITORIUM CAFE'", 50, 400), box("2,60 €", 800, 420), box("4 lug", 50, 450),
                box("RAVIOLI GOLOSI", 50, 600), box("8,00 €", 800, 620), box("3 lug", 50, 650),
            ),
            today,
        ),
    )

    @Test fun screenshotWithDateHeadingsAndSigns() = assertEquals(
        listOf(
            Payment(1250, "Pizzeria", today),
            Payment(-200000, "Stipendio", LocalDate(2026, 12, 16)),
            Payment(4000, "Benzina", LocalDate(2026, 12, 10)),
        ),
        it.screenshot(
            listOf(
                box("Saldo", 50, 60), box("1.500,00 €", 800, 60),
                box("Oggi", 50, 200), box("Pizzeria", 50, 300), box("-12,50", 800, 300),
                box("Ieri", 50, 500), box("Stipendio", 50, 600), box("2.000,00", 800, 600),
                box("10/12/2026", 50, 800), box("Benzina", 50, 900), box("-40,00", 800, 900),
            ),
            today,
        ),
    )

    @Test fun datesWithoutYearAreInThePast() {
        assertEquals(LocalDate(2025, 12, 25), it.parseDate("25 dicembre", today))
        assertEquals(LocalDate(2026, 7, 4), us.parseDate("07/04/2026", today))
        assertEquals(LocalDate(2026, 7, 4), us.parseDate("Jul 4", today))
        assertNull(it.parseDate("12.50", today))
        assertNull(it.parseDate("Marta", today))
    }
}
