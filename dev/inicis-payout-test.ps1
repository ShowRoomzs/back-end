<#
  이니시스 지급대행 — 실제 돈 소액 송금 확인(60 전환 계획서 9-3 R1 · R2). 확인용 서브몰(zt…)로만, 한 번에 5,000원까지만 보낸다.

    -Action balance   잔액 조회(읽기)
    -Action pay       지급 요청 — 실제 돈이 나간다
    -Action cancel    아직 송금되지 않은 지급 요청 삭제
    -Action result    송금 결과 조회(읽기)

  예) powershell -ExecutionPolicy Bypass -File dev\inicis-payout-test.ps1 -Action pay -IdMall zt12261701 -Amount 1000
  지급일(-PayDate yyyyMMdd)을 비우면 가장 이른 익일지급일을 쓴다: 15시 전이면 다음 영업일, 지났거나 쉬는 날이면 그다음 영업일.
  공휴일은 $Holidays 에 있는 날만 안다. cancel · result 는 pay 때 화면에 나온 지급일을 -PayDate 로 넣는다.
#>
param(
    [Parameter(Mandatory = $true)][ValidateSet('balance', 'pay', 'cancel', 'result')][string]$Action,
    [string]$IdMall = '',
    [int]$Amount = 1000,
    [string]$PayDate = '',
    [string]$BaseUrl = 'https://apiwi.inicis.com'
)

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Net.Http
[Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12

$Utf8 = New-Object System.Text.UTF8Encoding($false)
$MaxAmount = 5000
$Holidays = @('20270101')

function Get-KstNow { [DateTime]::UtcNow.AddHours(9) }
function Test-BusinessDay([DateTime]$day) {
    $day.DayOfWeek -notin 'Saturday', 'Sunday' -and $day.ToString('yyyyMMdd') -notin $Holidays
}
function Get-NextBusinessDay([DateTime]$day) {
    do { $day = $day.AddDays(1) } until (Test-BusinessDay $day)
    $day
}
function Get-EarliestPayDate([DateTime]$now) {
    $base = $now.Date
    if (-not (Test-BusinessDay $base) -or $now.Hour -ge 15) { $base = Get-NextBusinessDay $base }
    (Get-NextBusinessDay $base).ToString('yyyyMMdd')
}

function Invoke-Inicis([string]$method, [string]$path, $body) {
    $request = New-Object System.Net.Http.HttpRequestMessage((New-Object System.Net.Http.HttpMethod($method)), "$BaseUrl/rest/api/openmall$path")
    $requestId = "$([guid]::NewGuid())-$((Get-KstNow).ToString('yyyyMMddHHmmssfff'))"
    [void]$request.Headers.TryAddWithoutValidation('X-API-KEY', $script:key)
    [void]$request.Headers.TryAddWithoutValidation('X-Request-ID', $requestId)
    [void]$request.Headers.TryAddWithoutValidation('Accept', 'application/json')
    if ($null -ne $body) {
        $request.Content = New-Object System.Net.Http.StringContent(($body | ConvertTo-Json -Compress), $Utf8, 'application/json')
    }
    try {
        $response = $script:http.SendAsync($request).GetAwaiter().GetResult()
        $raw = $Utf8.GetString($response.Content.ReadAsByteArrayAsync().GetAwaiter().GetResult())
    } catch {
        throw "통신 실패 — 처리됐는지 알 수 없습니다. requestId $requestId / $($_.Exception.GetBaseException().Message)"
    }
    try { $json = $raw | ConvertFrom-Json } catch { $json = $null }
    if ($null -eq $json -or -not $json.code) {
        throw "응답을 해석할 수 없습니다 — HTTP $([int]$response.StatusCode) / requestId $requestId"
    }
    [pscustomobject]@{ Code = [string]$json.code; Msg = [string]$json.msg; RequestId = $requestId; Data = $json.data }
}

function Write-Reply([string]$label, $reply) {
    Write-Host ("  {0}: {1} · {2}" -f $label, $reply.Code, $reply.Msg)
    Write-Host ("    requestId {0}" -f $reply.RequestId) -ForegroundColor DarkGray
}

function Show-Balance {
    $today = (Get-KstNow).ToString('yyyyMMdd')
    $reply = Invoke-Inicis 'GET' "/paycheck?idMerchant=$([uri]::EscapeDataString($script:mid))&startDtPay=$today&endDtPay=$today" $null
    Write-Reply '잔액 조회' $reply
    if ($reply.Code -notin 'SD01', 'SD02') { throw 'MID · 키 확인에 실패했습니다.' }
    $row = @($reply.Data) | Where-Object { $_ } | Select-Object -First 1
    if ($reply.Code -eq 'SD02' -or -not $row -or "$($row.totalAmt)" -eq '') { Write-Host '  잔액 내역 없음'; return $null }
    Write-Host ("  잔액 {0:N0}원" -f [long]$row.totalAmt)
    return [long]$row.totalAmt
}

function New-PayRequest([string]$dml, [int]$amount) {
    [ordered]@{ idMerchant = $script:mid; idMall = $IdMall; dtPay = $PayDate; amtSupply = "$amount"; clService = '0'; svcDmlCd = $dml; svcType = 'REQ' }
}

try {
    if ($Action -ne 'balance') {
        # 실제 회원 서브몰(b · c + 숫자)에는 보내지 못하게 한다
        if ($IdMall -notmatch '^zt[0-9]{8}$') { throw '-IdMall 에 확인용 서브몰(zt + 숫자 8자리)을 넣어 주세요.' }
        if ($Action -eq 'pay') {
            if ($Amount -lt 1 -or $Amount -gt $MaxAmount) { throw "금액은 1 ~ $MaxAmount 원만 됩니다." }
            if (-not $PayDate) { $PayDate = Get-EarliestPayDate (Get-KstNow) }
        }
        if ($PayDate -notmatch '^20[0-9]{6}$') { throw '-PayDate 를 yyyyMMdd 로 넣어 주세요.' }
    }

    $http = New-Object System.Net.Http.HttpClient
    $http.Timeout = [TimeSpan]::FromSeconds(20)
    $mid = $env:INICIS_PAYOUTS_MID
    if (-not $mid) { $mid = "$(Read-Host 'MID')".Trim() }
    $key = $env:INICIS_PAYOUTS_API_KEY
    if (-not $key) {
        $secure = Read-Host '지급대행 API KEY(화면에 안 보임)' -AsSecureString
        $key = (New-Object System.Net.NetworkCredential('', $secure)).Password.Trim()
    }
    if (-not $mid -or -not $key) { throw 'MID 또는 키가 비어 있습니다.' }

    switch ($Action) {
        'balance' { [void](Show-Balance) }
        'pay' {
            $balance = Show-Balance
            Write-Host ''
            Write-Host "대상 서버: $BaseUrl"
            Write-Host "서브몰   : $IdMall"
            Write-Host "지급일   : $PayDate"
            Write-Host ("금액     : {0:N0}원" -f $Amount)
            if ($null -eq $balance -or $balance -lt $Amount) { Write-Host '잔액이 확인되지 않거나 부족합니다. 입금 전이면 송금되지 않을 수 있습니다.' -ForegroundColor Yellow }
            Write-Host '실제 돈이 나갑니다.' -ForegroundColor Yellow
            if ((Read-Host '진행하려면 금액을 숫자로 다시 입력') -cne "$Amount") { Write-Host '취소했습니다. 요청하지 않았습니다.'; exit 0 }
            $reply = Invoke-Inicis 'POST' '/payreq' (New-PayRequest 'INS' $Amount)
            Write-Reply '지급 요청' $reply
            if ($reply.Code -notin 'SB01', 'SB05') { Write-Host '[결론] 거절됨 — 돈은 나가지 않습니다.' -ForegroundColor Red; exit 2 }
            Write-Host "[결론] 접수됨. 지급일은 $PayDate 입니다. 아직 송금된 것은 아닙니다." -ForegroundColor Green
        }
        'cancel' {
            if ((Read-Host "$IdMall · $PayDate 지급 요청을 삭제하려면 YES 입력") -cne 'YES') { Write-Host '그대로 두었습니다.'; exit 0 }
            $reply = Invoke-Inicis 'POST' '/payreq' (New-PayRequest 'DEL' 0)
            Write-Reply '지급 요청 삭제' $reply
            if ($reply.Code -ne 'SB03') { Write-Host '[결론] 삭제되지 않았습니다 — 송금될 수 있습니다.' -ForegroundColor Red; exit 2 }
            Write-Host '[결론] 삭제됨.' -ForegroundColor Green
        }
        'result' {
            $reply = Invoke-Inicis 'GET' "/payresult?idMerchant=$([uri]::EscapeDataString($mid))&startDtPay=$PayDate&endDtPay=$PayDate&clService=0&svcType=REQ" $null
            Write-Reply '송금 결과 조회' $reply
            if ($reply.Code -notin 'SC01', 'SC02') { exit 2 }
            $rows = @(@($reply.Data) | Where-Object { $_ -and $_.idMall -eq $IdMall })
            if ($reply.Code -eq 'SC02' -or $rows.Count -eq 0) { Write-Host '[결론] 아직 결과가 없습니다. 나중에 다시 조회하세요.' -ForegroundColor Yellow; exit 0 }
            foreach ($row in $rows) {
                $account = "$($row.noAcct)"
                if ($account.Length -gt 4) { $account = '****' + $account.Substring($account.Length - 4) }
                $state = '실패'
                if ("$($row.clPay)" -eq '01') { $state = '성공' }
                Write-Host ("  {0} · {1:N0}원 · clPay {2} · 송금일 {3} · {4} {5}" -f $state, [long]$row.amtSupply, $row.clPay, $row.remitDtPay, $row.cdBank, $account)
            }
            Write-Host "[결론] 결과 $($rows.Count)건. 통장 입금액 · 적요와 맞는지 보세요." -ForegroundColor Green
        }
    }
} catch {
    Write-Host "[중단] $($_.Exception.Message)" -ForegroundColor Red
    exit 1
} finally {
    if ($http) { $http.Dispose() }
    $key = $null
}
