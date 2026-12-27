#!/usr/bin/env bash
# B-109 / B-128 / B-207 data repair: six analyst targets the research feed filed under the wrong
# company. Five are moved to the company the note is about; one is closed as a duplicate.
#
# Every row below was checked by hand (read-only SQL, 2026-12-27) against its own heading, its
# PDF link and the feed's id map, and is exactly the set the new FeedSubjectCheck rule refuses
# when re-run over all 7,898 feed rows on file: the dry run changed these six decisions and no
# others. The guard stops new ones arriving; this repairs the ones already on file.
#
# Run it ONCE, after the deploy that carries the B-207 duplicate closure, with the app up on this
# machine (the endpoint is loopback-only). It writes only through POST /api/analyst/refile, row by
# row; the psql parts are read-only. Re-running is harmless: a moved row answers 409 SAME_SYMBOL
# and a closed duplicate answers 409 "already closed as a duplicate".
#
# Order matters for one pair: #106 had marked #1630 as revised, so #106 moves first and reopens
# #1630, which then moves to the same company. The controller re-derives supersession after every
# call, so #1630 is marked revised again by #106 on its new ticker if that is still right.
#
# #7072 cannot move: the same Emkay note (same headline id 14050738, same PDF, target and date) is
# already filed correctly under NSE:ICICIAMC as #7143, so refile answers 200 CLOSED_AS_DUPLICATE
# and #7072 is kept under ICICIPRULI as status DUPLICATE, never measured, never counted.
set -u
BASE="${BASE:-http://127.0.0.1:8080}"
PSQL="/c/spring-boot-tutorial/postgresql-18.1-3-windows-x64-binaries/pgsql/bin/psql.exe"

# id <TAB> correct ticker <TAB> evidence
MOVES=$(cat <<'EOF'
106	NSE:ICICIAMC	"Buy ICICI Prudential AMC" Rs 3800 (Motilal, 2026-08-19) on the Bharat 22 ETF's id ICI15; PDF ICICI-Prudential-AMC; dedup key under ICICIAMC free
1630	NSE:ICICIAMC	"Buy ICICI Prudential AMC" Rs 3500 (Motilal, 2026-03-27) on the Bharat 22 ETF's id ICI15; PDF ICICI-Prudential-AMC; dedup key under ICICIAMC free
1494	NSE:LTF	"Buy Larsen and Toubro Finance" Rs 330 (Emkay, 2026-04-28) on L&T's id LT; PDF LT-Finance; Rs 330 against L&T's 4,037.70; key free
3001	NSE:LTF	"Buy Larsen and Toubro" Rs 240 (Sharekhan, 2025-06-23) on L&T's id LT; PDF Larsen-and-Toubro-Finance-Holdings; scored MISSED on L&T's price; key free
7902	NSE:LTF	"Buy Larsen and toubro Finance" Rs 370 (ICICI Securities, 2026-12-17) on L&T's id LT; PDF LT-Finance; Rs 370 against L&T's 4,285.80; key free
7072	NSE:ICICIAMC	"Buy ICICI Pru AMC" Rs 3800 (Emkay, 2026-10-13) on Prudential Life's id IPL01; same note as #7143 on ICICIAMC (headline 14050738) -> closed as DUPLICATE
EOF
)

ids=$(printf '%s\n' "$MOVES" | cut -f1 | paste -sd, -)

snapshot() {
  if [ ! -x "$PSQL" ]; then echo "(psql not found - skipping the $1 snapshot)"; return; fi
  PGPASSWORD=$(grep -E '^\s*password:' "$USERPROFILE/.intraday/application.yml" | head -1 \
      | sed -E "s/^\s*password:\s*//; s/\r$//; s/^['\"]//; s/['\"]\s*$//") \
  PGOPTIONS="-c default_transaction_read_only=on" \
  "$PSQL" -w -h localhost -U root -d tradingdb -X -P pager=off <<SQL </dev/null
\echo '== $1: the rows being repaired, their twin #7143, and the rows they marked as revised'
select id, symbol, status, superseded_by_target_id as superseded_by, price_at_call, broker_stated_price, matched_on
  from analyst_targets where id in ($ids, 7143) or superseded_by_target_id in ($ids) order by id;
\echo '== $1: ledger status counts'
select status, count(*) from analyst_targets group by 1 order by 2 desc;
SQL
}

snapshot "BEFORE"

echo
echo "== Repairing $(printf '%s\n' "$MOVES" | wc -l) rows"
ok=0; bad=0
while IFS=$'\t' read -r id sym why; do
  [ -z "$id" ] && continue
  printf '\n#%s -> %s\n   %s\n   ' "$id" "$sym" "$why"
  code=$(curl -s -o /tmp/b209-resp.json -w '%{http_code}' -X POST \
      --data-urlencode "id=$id" --data-urlencode "symbol=$sym" "$BASE/api/analyst/refile")
  echo "HTTP $code: $(head -c 400 /tmp/b209-resp.json)"
  if [ "$code" = "200" ]; then ok=$((ok+1)); else bad=$((bad+1)); fi
done <<< "$MOVES"
rm -f /tmp/b209-resp.json

echo
echo "== Repaired: $ok   Not repaired: $bad (a 409 on a re-run is expected)"
snapshot "AFTER"
