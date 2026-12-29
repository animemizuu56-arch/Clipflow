# Dijalankan dari folder android; tampilkan kegagalan sebagai anotasi.
{
  grep -E "^e: |What went wrong|FAILED" -A3 test.log
  for f in app/build/outputs/androidTest-results/connected/*/*.xml app/build/outputs/androidTest-results/connected/*/*/*.xml; do
    [ -f "$f" ] && grep -E "<testcase|<failure|Exception|Error:|Caused by|at com\.affm" "$f" | head -30
  done
} | head -60 | awk '{printf "%s%%0A", $0; if (NR%12==0) printf "\n"} END {printf "\n"}' | while IFS= read -r chunk; do echo "::error::$chunk"; done
