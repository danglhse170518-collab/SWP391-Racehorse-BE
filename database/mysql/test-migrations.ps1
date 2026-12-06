# Tests the RTMS MySQL migrations on a throw-away database, then removes it.
# Usage (PowerShell):  .\test-migrations.ps1            (user root)
#                      .\test-migrations.ps1 -User dev   (another MySQL account)
# The password is asked here and only kept in this process. No other database is touched.
param(
  [string]$User = 'root',
  [string]$MySqlHost = '127.0.0.1',
  [int]$Port = 3306,
  [string]$MySql = 'C:\Program Files\MySQL\MySQL Server 8.4\bin\mysql.exe'
)
$ErrorActionPreference = 'Stop'
$Db = 'rtms_migration_test'
$Here = Split-Path -Parent $MyInvocation.MyCommand.Path
if (-not (Test-Path $MySql)) { throw "mysql.exe not found at $MySql (use -MySql to point to it)" }

$secure = Read-Host -AsSecureString "MySQL password for $User"
$env:MYSQL_PWD = [Runtime.InteropServices.Marshal]::PtrToStringAuto([Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure))
$common = @("--user=$User", "--host=$MySqlHost", "--port=$Port", '--default-character-set=utf8mb4', '--batch', '--skip-column-names')

function Invoke-SqlFile([string]$file, [string]$database) {
  Write-Host "  running $(Split-Path -Leaf $file)"
  Get-Content $file -Raw -Encoding UTF8 | & $MySql @common $database
  if ($LASTEXITCODE -ne 0) { throw "failed: $file" }
}
function Get-Scalar([string]$sql, [string]$database = $Db) {
  $r = & $MySql @common $database -e $sql
  if ($LASTEXITCODE -ne 0) { throw "query failed: $sql" }
  return "$r".Trim()
}
function Test-Rejected([string]$label, [string]$sql) {
  $ErrorActionPreference = 'Continue'
  & $MySql @common $Db -e $sql 2>$null
  if ($LASTEXITCODE -eq 0) { Write-Host "  FAIL  $label was accepted" -ForegroundColor Red; $script:failed++ }
  else { Write-Host "  OK    $label is rejected" -ForegroundColor Green }
}
function Assert-Equal([string]$label, $actual, $expected) {
  if ("$actual" -eq "$expected") { Write-Host "  OK    $label = $actual" -ForegroundColor Green }
  else { Write-Host "  FAIL  $label = $actual (expected $expected)" -ForegroundColor Red; $script:failed++ }
}

$failed = 0
try {
  Write-Host "1. Create throw-away database $Db"
  & $MySql @common -e "DROP DATABASE IF EXISTS $Db; CREATE DATABASE $Db CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;"
  if ($LASTEXITCODE -ne 0) { throw 'cannot create the test database (check user, password and CREATE privilege)' }

  Write-Host '2. UP: V1, V2, V3, V4'
  Invoke-SqlFile "$Here\V1__create_tables.sql" $Db
  Invoke-SqlFile "$Here\V2__add_foreign_keys.sql" $Db
  Invoke-SqlFile "$Here\V3__seed_reference_data.sql" $Db
  Invoke-SqlFile "$Here\V4__extend_horse_registration.sql" $Db

  Write-Host '3. Check the structure'
  Assert-Equal 'tables' (Get-Scalar "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='$Db'") 49
  Assert-Equal 'foreign keys' (Get-Scalar "SELECT COUNT(*) FROM information_schema.referential_constraints WHERE constraint_schema='$Db'") 94
  Assert-Equal 'check constraints' (Get-Scalar "SELECT COUNT(*) FROM information_schema.check_constraints WHERE constraint_schema='$Db'") 45
  Assert-Equal 'roles' (Get-Scalar 'SELECT COUNT(*) FROM roles') 5
  Assert-Equal 'settings' (Get-Scalar 'SELECT COUNT(*) FROM system_settings') 33

  Write-Host '4. Check that bad data is rejected'
  Test-Rejected 'horse with sex X' "INSERT INTO horses (code,name,sex,life_status) VALUES ('HR-T1','Test','X','ACTIVE')"
  Test-Rejected 'horse pointing to a missing owner' "INSERT INTO horses (code,name,sex,life_status,owner_id) VALUES ('HR-T2','Test','MALE','ACTIVE',999999)"
  Test-Rejected 'payment with amount 0' "INSERT INTO payments (invoice_id,amount,method,paid_at) VALUES (1,0,'CASH',NOW())"

  Write-Host '5. DOWN: U4, U3, U2, U1'
  Invoke-SqlFile "$Here\down\U4__revert_horse_registration.sql" $Db
  Invoke-SqlFile "$Here\down\U3__delete_reference_data.sql" $Db
  Invoke-SqlFile "$Here\down\U2__drop_foreign_keys.sql" $Db
  Invoke-SqlFile "$Here\down\U1__drop_tables.sql" $Db
  Assert-Equal 'tables after DOWN' (Get-Scalar "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='$Db'") 0
}
finally {
  Write-Host "6. Remove $Db"
  & $MySql @common -e "DROP DATABASE IF EXISTS $Db;" | Out-Null
  Remove-Item Env:\MYSQL_PWD -ErrorAction SilentlyContinue
}
if ($failed -eq 0) { Write-Host 'ALL CHECKS PASSED' -ForegroundColor Green } else { Write-Host "$failed CHECK(S) FAILED" -ForegroundColor Red; exit 1 }
