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

    /** Parole lette davvero da Tesseract in due schermate inventate, chiara e scura, con i disegni delle icone. */
    @Test fun wordsFromAScreenshotBecomePayments() = listOf(LIGHT_WORDS, DARK_WORDS).forEach { words ->
        val boxes = joinWords(words.trim().lines().map { line ->
            val (left, top, right, bottom, text) = line.trim().split(" ", limit = 5)
            TextBox(text, left.toInt(), top.toInt(), right.toInt(), bottom.toInt())
        })
        val today = LocalDate(2026, 12, 16)
        assertEquals(
            listOf(
                Payment(1_832, "Esselunga", today), Payment(250, "Bar Sport", today), Payment(-2_500, "Mario Rossi", today),
                Payment(4_500, "Q8 Easy", LocalDate(2026, 12, 15)), Payment(112_999, "Amazon.it", LocalDate(2026, 12, 15)),
                Payment(1_299, "Netflix", LocalDate(2026, 12, 15)), Payment(910, "Trenitalia", LocalDate(2026, 12, 4)),
                Payment(785, "Farmacia Centrale", LocalDate(2026, 12, 4)),
            ),
            PaymentParser(MoneyFormat("€"), "EUR").screenshot(boxes, today),
        )
    }
}

private const val LIGHT_WORDS = """
64 41 160 71 10:58
66 165 442 221 Movimenti
62 306 148 330 OGGI
194 401 395 446 Esselunga
190 462 352 488 Alimentari
367 474 371 478 -
386 464 467 488 10:42
848 428 981 466 -18,32
996 428 1019 461 €
57 397 153 493 6
194 594 261 625 Bar
275 593 384 636 Sport
57 587 153 683 O
194 653 341 678 Ristoranti
355 664 359 668 -
372 654 455 678 08:05
873 618 981 656 -2,50
996 618 1019 651 €
194 783 308 816 Mario
326 783 426 816 Rossi
57 777 153 873 O
194 842 318 868 Bonifico
332 843 455 868 ricevuto
848 808 981 846 +25,00
996 808 1019 840 €
61 946 126 970 IERI
193 1043 247 1083 Q8
265 1044 353 1086 Easy
848 1068 981 1106 -45,00
996 1068 1019 1101 €
57 1037 153 1133 ©
192 1102 369 1128 Carburante
383 1114 387 1118 -
402 1104 477 1128 19:21
190 1233 397 1266 Amazon.it
786 1259 825 1290 -1
850 1258 981 1296 129,99
996 1258 1019 1291 €
57 1227 153 1323 O
192 1292 340 1326 Shopping
354 1304 358 1308 -
373 1294 454 1318 13:02
194 1421 324 1456 Netflix
848 1448 981 1486 -12,99
996 1448 1019 1481 €
57 1417 153 1513 O
190 1482 417 1508 Abbonamento
431 1494 434 1498 -
448 1484 531 1508 03:00
61 1586 79 1610 4
90 1584 245 1610 dicembre
258 1586 332 1610 2026
190 1681 377 1716 Trenitalia
57 1677 153 1773 0
191 1743 330 1776 Trasporti
344 1754 348 1758 -
361 1744 439 1768 07:31
873 1708 981 1746 -9,10
996 1708 1019 1741 €
194 1873 375 1906 Farmacia
393 1871 562 1906 Centrale
57 1867 153 1963 0
192 1932 287 1958 Salute
301 1944 304 1948 -
320 1934 401 1958 18:40
873 1898 981 1936 -7,85
996 1898 1019 1931 €
"""

private const val DARK_WORDS = """
64 41 160 71 10:58
66 165 442 221 Movimenti
62 305 148 330 OGGI
194 401 395 446 Esselunga
848 428 981 466 -18,32
996 428 1019 461 €
57 397 153 493 ©
190 462 353 488 Alimentari
367 474 371 478 -
386 463 467 488 10:42
194 593 261 626 Bar
275 593 384 636 Sport
193 653 341 678 Ristoranti
355 664 359 668 -
372 653 455 678 08:05
873 618 981 656 -2,50
996 618 1019 651 €
57 587 153 683 ©
194 783 308 816 Mario
326 783 426 816 Rossi
88 808 122 842 M
193 842 318 868 Bonifico
332 843 455 868 ricevuto
848 808 981 846 +25,00
996 808 1019 840 €
61 946 127 970 IERI
193 1043 247 1083 Q8
265 1043 353 1086 Easy
848 1068 981 1106 -45,00
996 1068 1019 1101 €
57 1037 153 1133 ®
192 1102 370 1128 Carburante
383 1114 387 1118 -
402 1104 478 1128 19:21
190 1233 397 1266 Amazon.it
786 1258 825 1290 -1
850 1258 981 1296 129,99
996 1258 1019 1291 €
57 1227 153 1323 @
192 1292 340 1326 Shopping
354 1304 358 1308 -
373 1293 455 1318 13:02
194 1421 324 1456 Netflix
57 1417 153 1513 ®
190 1482 417 1508 Abbonamento
430 1494 434 1498 -
448 1483 531 1508 03:00
848 1448 981 1486 -12,99
996 1448 1019 1481 €
61 1586 79 1610 4
90 1584 246 1610 dicembre
258 1585 333 1610 2026
190 1681 377 1716 Trenitalia
873 1708 981 1746 -9,10
996 1708 1019 1741 €
190 1743 330 1776 Trasporti
344 1754 348 1758 -
361 1743 439 1768 07:31
194 1873 375 1906 Farmacia
393 1871 562 1906 Centrale
192 1932 287 1958 Salute
300 1944 304 1948 -
319 1933 401 1958 18:40
873 1898 981 1936 -7,85
996 1898 1019 1931 €
"""
