#!/usr/bin/env bash
# B-200 data repair: move the analyst targets the research feed filed under the wrong company.
#
# Every row below was checked by hand against its own heading, its PDF link and the feed's id
# map. The guard added in the same change (FeedSubjectCheck) stops new ones arriving; this
# moves the ones already on file. Nothing here is automatic: an automatic re-file was measured
# to move renamed companies' notes to whoever now owns the old name (Tata Motors -> TMCV).
#
# Run it ONCE, with the app up on this machine (the endpoint is loopback-only), on the build
# that contains POST /api/analyst/refile. It writes only through that endpoint, row by row;
# the psql parts are read-only. Re-running is harmless: a moved row answers 409 SAME_SYMBOL.
#
# What each move does (AnalystTargetRefileService): files the row under the right ticker,
# recomputes its dedup key, clears everything measured against the wrong stock and the price
# the feed quoted (it was the wrong company's), reopens the genuine calls it had marked as
# revised, then re-derives supersession. The next 13:20 pass measures the moved rows first.
set -u
BASE="${BASE:-http://127.0.0.1:8080}"
PSQL="/c/spring-boot-tutorial/postgresql-18.1-3-windows-x64-binaries/pgsql/bin/psql.exe"

# id <TAB> correct ticker <TAB> evidence
MOVES=$(cat <<'EOF'
743	NSE:THYROCARE	"Buy Thyrocare Technologies" (ICICI Securities) on Sandhar's id STL05; scored REACHED on Sandhar's price
1883	NSE:SAFARI	"Hold Safari Industries India" (Prabhudas) on Solar Industries' id SE20; quoted price 13,447 is Solar's
1976	NSE:AJANTPHARM	"Buy Ajanta Pharma" (Prabhudas) on Aurobindo's id AP; marked genuine Aurobindo call 3128 as revised
4762	NSE:DRREDDY	"Reduce Dr. Reddy's Laboratories" (Prabhudas) on Divi's id DL03; marked genuine Divi's call 5476 as revised
6780	NSE:ACC	"Buy ACC" (Emkay) on Atmastco's id AL19
6810	NSE:ACC	"Neutral ACC" (Motilal) on Atmastco's id AL19
6841	NSE:ROSSARI	"Buy Rossari Biotech" (KR Choksey) on Rajputana Bio's id RBL02
6845	NSE:UGROCAP	"Buy Ugro Capital" (Centrum) on Urban Company's id UCL02
6844	NSE:JKCEMENT	"Buy JK Cement" (Motilal, Jan 2024) on JSW Cement's id JCL02
476	NSE:IOC	"Neutral IOCL" Rs 150 (Motilal) on KIOCL's id KIO; quoted price 365.75 is KIOCL's
7548	NSE:IOC	"Neutral IOCL" Rs 135 (Motilal) on KIOCL's id KIO; quoted price 325.35 is KIOCL's
6474	NSE:HIKAL	"Buy Hikal" (Anand Rathi) on row ids ABB+HCI; filed under the first id; scored MISSED on ABB's price
1957	NSE:MAHLIFE	"Mahindra Lifespaces" (Motilal) on row ids QC+GC16; filed under Quess
1958	NSE:LICHSGFIN	"LIC Housing Finance" (Motilal) on row ids QC+LIC; filed under Quess
1959	NSE:CDSL	"CDSL" (Motilal) on row ids QC+CDS; filed under Quess
1960	NSE:BAJAJHFL	"Bajaj Housing Finance" (Motilal) on row ids QC+BHFL; filed under Quess
3560	NSE:LTTS	"Larsen and Toubro Technology" (Motilal) on row ids LI09+LTS; filed under LTIMindtree
5042	NSE:LTF	"Larsen and Toubro Finance" (Emkay) on row ids LI09+LFH; filed under LTIMindtree
5277	NSE:GLENMARK	"Glenmark Pharmaceuticals" (ICICI Securities) on row ids TP06+GP08; filed under Torrent Pharma
5470	NSE:MGL	"Mahanagar Gas" (ICICI Securities) on row ids TCI04+MG02; filed under TCI
6146	NSE:SRF	"SRF" (Motilal) on row ids AP29+SRF; filed under Alembic Pharma
7666	NSE:DABUR	"Neutral Dabur" (Motilal) on row ids SII01+DI; filed under Safari
7667	NSE:BHARATFORG	"Bharat Forge" (Motilal) on row ids SII01+BFC; filed under Safari
774	NSE:SHOPERSTOP	"Hold Shoppers Stop" (ICICI Securities) on the rights-entitlement line SHOPER-RE; quoted 46.3 is the entitlement's price
1869	NSE:ABFRL	"Aditya Birla Fashion and Retail" (Motilal) on the rights-entitlement line ABFRL-RE; closed UNPRICEABLE in B-199
1711	NSE:BHARTIARTL	"Buy Bharti Airtel" (Motilal) on the partly-paid line AIRTELPP; closed UNPRICEABLE in B-199
5025	NSE:LTF	"Larsen and Toubro Finance Holdings" (Sharekhan) on the rights-entitlement line L&TFH-RE; closed UNPRICEABLE in B-199
EOF
)

ids=$(printf '%s\n' "$MOVES" | cut -f1 | paste -sd, -)

snapshot() {
  if [ ! -x "$PSQL" ]; then echo "(psql not found - skipping the $1 snapshot)"; return; fi
  PGPASSWORD=$(grep -E '^\s*password:' "$USERPROFILE/.intraday/application.yml" | head -1 \
      | sed -E "s/^\s*password:\s*//; s/\r$//; s/^['\"]//; s/['\"]\s*$//") \
  PGOPTIONS="-c default_transaction_read_only=on" \
  "$PSQL" -w -h localhost -U root -d tradingdb -X -P pager=off <<SQL </dev/null
\echo '== $1: the rows being moved, and the rows they marked as revised'
select id, symbol, status, superseded_by_target_id as superseded_by, price_at_call, broker_stated_price, matched_on
  from analyst_targets where id in ($ids) or superseded_by_target_id in ($ids) order by id;
\echo '== $1: ledger status counts'
select status, count(*) from analyst_targets group by 1 order by 2 desc;
SQL
}

snapshot "BEFORE"

echo
echo "== Moving $(printf '%s\n' "$MOVES" | wc -l) rows"
ok=0; bad=0
while IFS=$'\t' read -r id sym why; do
  [ -z "$id" ] && continue
  printf '\n#%s -> %s\n   %s\n   ' "$id" "$sym" "$why"
  code=$(curl -s -o /tmp/b200-resp.json -w '%{http_code}' -X POST \
      --data-urlencode "id=$id" --data-urlencode "symbol=$sym" "$BASE/api/analyst/refile")
  echo "HTTP $code: $(head -c 400 /tmp/b200-resp.json)"
  if [ "$code" = "200" ]; then ok=$((ok+1)); else bad=$((bad+1)); fi
done <<< "$MOVES"
rm -f /tmp/b200-resp.json

echo
echo "== Moved: $ok   Not moved: $bad (a 409 SAME_SYMBOL on a re-run is expected)"
snapshot "AFTER"
