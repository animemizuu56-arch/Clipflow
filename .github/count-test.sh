# Gagalkan job bila tidak ada test yang benar-benar berjalan.
results=app/build/outputs/androidTest-results
total=$(grep -rho "<testcase " "$results" | wc -l)
names=$(grep -rhoE '<testcase name="[^"]+"[^>]*time="[^"]+"' "$results" | sed -E 's/<testcase name="([^"]+)".*time="([^"]+)"/\1 (\2 dtk)/' | tr '\n' ';')
echo "::notice::Test dijalankan: $total. $names"
[ "$total" -ge 18 ]
