package app.budgetmensile

/** Tipi di spesa riconoscibili dal nome. È solo una proposta, che l'utente può correggere una volta per tutte. */
enum class Kind(val need: Boolean, words: String) {
    Groceries(
        true,
        "supermercat|alimentar|spesa alimentare|grocer|esselunga|conad|coop|lidl|eurospin|carrefour|aldi|penny|pam|despar|" +
            "interspar|iper|bennet|tigros|naturasi|macelleria|panificio|panetteria|fruttivendolo|tesco|sainsbury|walmart|" +
            "kroger|mercadona|edeka|rewe|auchan|cibo",
    ),
    Home(true, "affitto|rent|mutuo|mortgage|condominio|bollett|luce|gas|acqua|enel|eni plenitude|a2a|iren|hera|casa|utilit|electric|water bill"),
    Phone(true, "windtre|wind tre|vodafone|tim|iliad|fastweb|ho mobile|very mobile|internet|telefono|phone bill"),
    Transport(
        true,
        "benzina|carburante|rifornimento|fuel|petrol|gas station|q8|tamoil|esso|shell|agip|parchegg|parking|telepass|autostrad|" +
            "trenitalia|italo|atac|metro|bus|treno|train|taxi|uber|trasport|transport|bollo|assicurazione auto",
    ),
    Health(true, "farmacia|pharmacy|medico|dentista|dentist|doctor|ospedale|ticket sanitario|ottico|salute|health"),
    EatingOut(
        false,
        "bar|caff[eèé]|coffee|cafe|café|colazione|starbucks|ristorante|restaurant|pizzeria|pizza|trattoria|osteria|mcdonald|" +
            "burger|sushi|gelateria|pub|just eat|deliveroo|glovo|uber eats",
    ),
    Subscriptions(false, "netflix|spotify|disney|prime video|youtube|dazn|now tv|playstation|xbox|nintendo|steam|icloud|abbonament|subscription"),
    Fun(false, "cinema|teatro|theatre|concert|museo|museum|ticketone|palestra|gym|booking|airbnb|hotel|viaggi|travel|ryanair|svago|fun"),
    Shopping(false, "amazon|zalando|zara|h&m|ikea|mediaworld|unieuro|decathlon|shein|temu|vinted|ebay|abbigliamento|clothes|scarpe|regal|gift|fiori"),
    ;

    // L'inizio di parola evita "bar" dentro "sbarco"; le parole corte devono finire lì.
    internal val regex = Regex(words.split("|").joinToString("|", "(?<!\\p{L})(?:", ")") { if (it.length <= 5) "$it(?!\\p{L})" else it })
}

/** Il nome più specifico vince: "Uber Eats" è un ristorante, non un taxi. */
fun guessKind(text: String): Kind? {
    val lower = text.lowercase()
    return Kind.entries.mapNotNull { kind -> kind.regex.find(lower)?.let { kind to it.value.length } }.maxByOrNull { it.second }?.first
}
