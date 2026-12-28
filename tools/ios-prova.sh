#!/bin/bash
# Apre l'app nel simulatore con dati inventati, controlla che scarichi i prezzi veri e salva le schermate in prova/.
# Uso: tools/ios-prova.sh <id del simulatore> <Budget.app>
set -euo pipefail
SIM=$1; APP=$2; ID=io.github.t4gema.tasmoney
mkdir -p prova
xcrun simctl bootstatus "$SIM"
xcrun simctl install "$SIM" "$APP"
avvia() { xcrun simctl launch --terminate-running-process --stdout="$PWD/prova/log.txt" --stderr="$PWD/prova/errori.txt" "$SIM" $ID -AppleLanguages "(it)" -AppleLocale it_IT; sleep "$1"; }
foto() { xcrun simctl io "$SIM" screenshot "prova/$1.png"; }
avvia 20; foto 1-primo-avvio
xcrun simctl terminate "$SIM" $ID
DATI=$(xcrun simctl get_app_container "$SIM" $ID data)
DB=$(find "$DATI" -name budget.db)
sqlite3 "$DB" <<'SQL'
INSERT OR REPLACE INTO setting(key, value) VALUES ('guide', 'done');
INSERT INTO period(start_date, next_payday, budget_cents) VALUES (date('now','-5 day'), date('now','+25 day'), 120000);
INSERT INTO expense(period_id, amount_cents, note, date, created_at) VALUES (1, 4250, 'Spesa', date('now'), 1), (1, 1890, 'Pizza', date('now','-1 day'), 1);
INSERT INTO account(name, opening_cents, opened_on, opened_at) VALUES ('Conto', 250000, date('now','-5 day'), 1);
INSERT INTO pillar(name) VALUES ('Lungo termine');
INSERT INTO holding(pillar_id, name, quantity, cost, price, opened_on, opened_at, priced_on, isin, kind)
  SELECT max(id), 'ETF di prova', 1000000000, 10000000000, 10000000000, date('now'), 1, date('now'), 'IE00B4L5Y983', 'E' FROM pillar;
SQL
avvia 45; foto 2-home
xcrun simctl ui "$SIM" appearance dark; sleep 3; foto 3-scuro
sqlite3 "$DB" "SELECT 'schema ' || user_version FROM pragma_user_version; SELECT 'prezzo ' || isin || ' ' || day || ' ' || (price / 1e8) FROM quote;" | tee prova/prezzi.txt
xcrun simctl spawn "$SIM" launchctl list | grep "$ID" || { echo "L'app si è chiusa da sola"; cat prova/errori.txt; exit 1; }
grep -q "^prezzo" prova/prezzi.txt || { echo "Nessun prezzo scaricato"; exit 1; }
find "$DATI" -type f -size +200k -exec ls -la {} \;
