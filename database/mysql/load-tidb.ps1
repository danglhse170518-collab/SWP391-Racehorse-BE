# Chay script SQL len TiDB Cloud (hoac MySQL bat ky co SSL); mat khau duoc hoi ngay trong terminal, khong luu lai.
#
# Nap lan dau (database trong):  V1 -> V2 -> V3
#   .\database\mysql\load-tidb.ps1 -DbHost <host> -User <prefix>.root
# Chay migration moi (V4, V5...) len database da co:
#   .\database\mysql\load-tidb.ps1 -DbHost <host> -User <prefix>.root -Files V4__add_x.sql
#   (nhieu file: -Files V4__a.sql,V5__b.sql - chay dung thu tu da ghi)
param(
  [Parameter(Mandatory = $true)][string]$DbHost,
  [Parameter(Mandatory = $true)][string]$User,
  [int]$Port = 4000,
  [string]$Database = 'rtms',
  [string[]]$Files,
  [string]$MySql = 'C:\Program Files\MySQL\MySQL Server 8.4\bin\mysql.exe'
)
$ErrorActionPreference = 'Stop'
$Here = Split-Path -Parent $MyInvocation.MyCommand.Path
if (-not (Test-Path $MySql)) { throw "Khong thay mysql.exe tai $MySql (dung -MySql de chi duong dan)" }

$initial = -not $Files
if ($initial) { $Files = 'V1__create_tables.sql', 'V2__add_foreign_keys.sql', 'V3__seed_reference_data.sql' }
$paths = foreach ($f in $Files) {
  $p = if ([IO.Path]::IsPathRooted($f)) { $f } else { Join-Path $Here $f }
  if (-not (Test-Path $p)) { throw "Khong thay file $p" }
  $p
}

$secure = Read-Host -AsSecureString "Mat khau cua $User"
$env:MYSQL_PWD = [Runtime.InteropServices.Marshal]::PtrToStringAuto([Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure))
$common = @("--host=$DbHost", "--port=$Port", "--user=$User", '--ssl-mode=REQUIRED', '--default-character-set=utf8mb4')
try {
  if ($initial) {
    Write-Host "1. Tao database $Database (neu chua co)"
    & $MySql @common -e "CREATE DATABASE IF NOT EXISTS $Database CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;"
    if ($LASTEXITCODE -ne 0) { throw 'Khong ket noi duoc - kiem tra host, user, mat khau.' }
    $tables = "$(& $MySql @common -N $Database -e "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='$Database';")".Trim()
    if ([int]$tables -gt 0) { throw "Database $Database da co $tables bang - khong nap de. Muon chay migration moi thi dung -Files V4__....sql" }
  }

  foreach ($p in $paths) {
    Write-Host "2. Chay $(Split-Path -Leaf $p)"
    Get-Content $p -Raw -Encoding UTF8 | & $MySql @common $Database
    if ($LASTEXITCODE -ne 0) { throw "Loi khi chay $(Split-Path -Leaf $p) - cac file truoc no da chay xong." }
  }

  Write-Host '3. Kiem tra'
  & $MySql @common -N $Database -e "SELECT CONCAT('tables=', COUNT(*)) FROM information_schema.tables WHERE table_schema='$Database'; SELECT CONCAT('foreign keys=', COUNT(*)) FROM information_schema.referential_constraints WHERE constraint_schema='$Database'; SELECT CONCAT('roles=', COUNT(*)) FROM roles;"
  Write-Host 'XONG' -ForegroundColor Green
}
finally {
  Remove-Item Env:\MYSQL_PWD -ErrorAction SilentlyContinue
}
