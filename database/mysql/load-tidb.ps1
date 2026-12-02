# Nap V1 -> V2 -> V3 vao TiDB Cloud (hoac MySQL bat ky co SSL); mat khau duoc hoi ngay trong terminal.
# Cach dung:  .\database\mysql\load-tidb.ps1 -DbHost <host> -User <user> [-Port 4000] [-Database rtms]
param(
  [Parameter(Mandatory = $true)][string]$DbHost,
  [Parameter(Mandatory = $true)][string]$User,
  [int]$Port = 4000,
  [string]$Database = 'rtms',
  [string]$MySql = 'C:\Program Files\MySQL\MySQL Server 8.4\bin\mysql.exe'
)
$ErrorActionPreference = 'Stop'
$Here = Split-Path -Parent $MyInvocation.MyCommand.Path
if (-not (Test-Path $MySql)) { throw "Khong thay mysql.exe tai $MySql (dung -MySql de chi duong dan)" }

$secure = Read-Host -AsSecureString "Mat khau cua $User"
$env:MYSQL_PWD = [Runtime.InteropServices.Marshal]::PtrToStringAuto([Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure))
$common = @("--host=$DbHost", "--port=$Port", "--user=$User", '--ssl-mode=REQUIRED', '--default-character-set=utf8mb4')
try {
  Write-Host "1. Tao database $Database (neu chua co)"
  & $MySql @common -e "CREATE DATABASE IF NOT EXISTS $Database CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;"
  if ($LASTEXITCODE -ne 0) { throw 'Khong ket noi duoc - kiem tra host, user, mat khau.' }

  $tables = "$(& $MySql @common -N $Database -e "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='$Database';")".Trim()
  if ([int]$tables -gt 0) { throw "Database $Database da co $tables bang - khong nap de. Xoa database truoc neu muon nap lai." }

  foreach ($f in 'V1__create_tables.sql', 'V2__add_foreign_keys.sql', 'V3__seed_reference_data.sql') {
    Write-Host "2. Chay $f"
    Get-Content (Join-Path $Here $f) -Raw -Encoding UTF8 | & $MySql @common $Database
    if ($LASTEXITCODE -ne 0) { throw "Loi khi chay $f" }
  }

  Write-Host '3. Kiem tra'
  & $MySql @common -N $Database -e "SELECT CONCAT('tables=', COUNT(*)) FROM information_schema.tables WHERE table_schema='$Database'; SELECT CONCAT('foreign keys=', COUNT(*)) FROM information_schema.referential_constraints WHERE constraint_schema='$Database'; SELECT CONCAT('roles=', COUNT(*)) FROM roles;"
  Write-Host 'XONG' -ForegroundColor Green
}
finally {
  Remove-Item Env:\MYSQL_PWD -ErrorAction SilentlyContinue
}
