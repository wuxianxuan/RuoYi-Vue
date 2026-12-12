# Stock list + industry sync script
# Fetches all A-shares (code/name/industry) from Eastmoney clist, upserts into local MySQL
# Usage: pwsh -File tools/sync_stock_list.ps1
# Scheduled via DeepSeek Harness every Friday, replaces RuoYi task 3

$ErrorActionPreference = "Stop"

$pageSize = 5000
$apiBase = "https://push2.eastmoney.com/api/qt/clist/get"
$fs = "m:0+t:6,m:0+t:80,m:1+t:2,m:1+t:23,m:0+t:81+s:2048"
$fsEncoded = [uri]::EscapeDataString($fs)
$headers = @{
    "User-Agent" = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36"
    "Referer"    = "https://quote.eastmoney.com/"
}

# 1) fetch all stocks
$all = @()
$page = 1
$total = [int]::MaxValue
Write-Output "Fetching Eastmoney stock list..."
while (($all.Count -lt $total) -and ($page -le 20)) {
    $url = "$apiBase`?pn=$page&pz=$pageSize&po=1&np=1&fltt=2&invt=2&fid=f12&fs=$fsEncoded&fields=f12,f14,f100"
    try {
        $resp = Invoke-RestMethod -Uri $url -Headers $headers -TimeoutSec 40
    } catch {
        Write-Output "Fetch failed page=$page : $($_.Exception.Message)"
        break
    }
    if ($page -eq 1) { $total = [int]$resp.data.total }
    $diff = $resp.data.diff
    if (-not $diff -or $diff.Count -eq 0) { break }
    foreach ($d in $diff) {
        $all += [PSCustomObject]@{ code = $d.f12; name = $d.f14; industry = $d.f100 }
    }
    Write-Output "  page $page : $($all.Count) / $total"
    if ($diff.Count -lt $pageSize) { break }
    $page++
}

if ($all.Count -eq 0) {
    Write-Output "Got 0 stocks, abort"
    exit 1
}
Write-Output "Fetched $($all.Count) stocks"

# 2) build SQL
$sqlFile = Join-Path $env:TEMP ("stock_list_sync_" + (Get-Date -Format "yyyyMMddHHmmss") + ".sql")
$sb = [System.Text.StringBuilder]::new()
$insertCount = 0
foreach ($s in $all) {
    $code = $s.code
    if (-not $code -or $code.Length -lt 6) { continue }
    $first = $code.Substring(0, 1)
    if ($first -eq '6') { $market = 'SH' }
    elseif ($first -eq '0' -or $first -eq '3') { $market = 'SZ' }
    elseif ($first -eq '9' -or $first -eq '8' -or $first -eq '4') { $market = 'BJ' }
    else { $market = '' }
    $name = ($s.name -replace "'", "''")
    $industry = if ($s.industry) { ($s.industry -replace "'", "''") } else { "" }
    $sql = "insert into stock (stock_code, stock_name, market, industry, create_by, create_time, update_by, update_time) values ('$code','$name','$market','$industry','system',sysdate(),'system',sysdate()) on duplicate key update stock_name=values(stock_name), industry=values(industry), update_time=sysdate();"
    [void]$sb.AppendLine($sql)
    $insertCount++
}
Set-Content -Path $sqlFile -Value $sb.ToString() -Encoding UTF8
Write-Output "Built SQL: $insertCount rows -> $sqlFile"

# 3) import into MySQL
docker cp $sqlFile mysql-db:/tmp/stock_list_sync.sql 2>&1 | Out-Null
docker exec mysql-db sh -c "mysql -utest -pwxx201233 --default-character-set=utf8mb4 ry-vue < /tmp/stock_list_sync.sql" 2>&1 | Where-Object { $_ -notmatch 'Warning' }

# 4) verify
$verify = docker exec mysql-db mysql -utest -pwxx201233 --default-character-set=utf8mb4 ry-vue -e "select count(*) as total, count(industry) as has_industry from stock;" 2>&1 | Where-Object { $_ -notmatch 'Warning' }
Write-Output "Sync done:"
Write-Output $verify
