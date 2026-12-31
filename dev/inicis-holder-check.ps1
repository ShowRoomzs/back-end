<#
  이니시스 지급대행 — 서브몰 등록이 예금주 불일치를 거절하는지 확인한다(60 전환 계획서 Q7 · D-5).

  하는 일
    1) 잔액 조회(읽기)로 MID · 키 확인
    2) 본인 계좌 + 틀린 예금주로 서브몰 등록(INS)
    3) 같은 정보 + 맞는 예금주로 등록(INS) 또는 정정(UPD) — 2)의 거절이 이름 때문인지 가르는 대조군
  돈은 나가지 않는다(지급 요청 payreq 를 부르지 않는다). 다만 이니시스에 테스트 서브몰 1개가 남고, 지우는 API 는 없다.
  키는 화면에 보이지 않고, 입력값은 파일에 저장하지 않는다. 계좌 · 이름은 입력할 때 화면에 보이니 결과는 [2/3] 부터만 공유한다.

  실행: powershell -ExecutionPolicy Bypass -File dev\inicis-holder-check.ps1
#>
param([string]$BaseUrl = 'https://apiwi.inicis.com')

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Net.Http
[Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12

$Utf8 = New-Object System.Text.UTF8Encoding($false)
$WrongHolder = '예금주불일치테스트'

function Get-KstNow { [DateTime]::UtcNow.AddHours(9) }
function ConvertTo-Enc([string]$text) { [Convert]::ToBase64String($Utf8.GetBytes($text)) }
function Get-Digits([string]$text) { $text -replace '[^0-9]', '' }

function Get-UserHash([string]$mid, [string]$account, [string]$key) {
    $sha = [System.Security.Cryptography.SHA256]::Create()
    $plain = (Get-KstNow).ToString('yyyyMMdd') + $mid + $account + $key
    -join ($sha.ComputeHash($Utf8.GetBytes($plain)) | ForEach-Object { $_.ToString('x2') })
}

function Read-Valid([string]$prompt, [scriptblock]$check, [string]$hint) {
    for ($i = 0; $i -lt 5; $i++) {
        $value = "$(Read-Host $prompt)".Trim()
        if (& $check $value) { return $value }
        Write-Host "  -> $hint" -ForegroundColor Yellow
    }
    throw '입력값이 계속 맞지 않아 멈춥니다.'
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
    [pscustomobject]@{ Code = [string]$json.code; Msg = [string]$json.msg; RequestId = $requestId }
}

function New-SubMall([string]$holder, [string]$dml) {
    [ordered]@{
        idMerchant = $script:mid; idMall = $script:idMall; clId = '2'; nmComp = '쇼룸즈테스트'
        nmBoss = ConvertTo-Enc $script:name; nmRegist = ConvertTo-Enc $holder
        cdBank = $script:bank; noAcct = ConvertTo-Enc $script:account
        noTel = ConvertTo-Enc $script:phone; noEmail = ConvertTo-Enc $script:email; bthDt = ConvertTo-Enc $script:birth
        svcDmlCd = $dml; svcType = 'REQ'; userHash = Get-UserHash $script:mid $script:account $script:key
    }
}

function Write-Reply([string]$label, $reply) {
    Write-Host ("  {0}: {1} · {2}" -f $label, $reply.Code, $reply.Msg)
    Write-Host ("    requestId {0}" -f $reply.RequestId) -ForegroundColor DarkGray
}

function Write-Verdict([string]$title, [string[]]$lines, [string]$color) {
    Write-Host ''
    Write-Host "[결론] $title" -ForegroundColor $color
    $lines | ForEach-Object { Write-Host "  $_" }
}

try {
    $http = New-Object System.Net.Http.HttpClient
    $http.Timeout = [TimeSpan]::FromSeconds(20)

    Write-Host '== 이니시스 예금주 검증 확인 ==' -ForegroundColor Cyan
    $mid = $env:INICIS_PAYOUTS_MID
    if (-not $mid) { $mid = Read-Valid 'MID' { param($v) $v.Length -ge 1 -and $v.Length -le 10 } '10자 이하로 넣어 주세요.' }
    $key = $env:INICIS_PAYOUTS_API_KEY
    if (-not $key) {
        $secure = Read-Host '지급대행 API KEY(화면에 안 보임)' -AsSecureString
        $key = (New-Object System.Net.NetworkCredential('', $secure)).Password.Trim()
    }
    if (-not $key) { throw '키가 비어 있습니다.' }

    Write-Host ''
    Write-Host '[1/3] MID · 키 확인(잔액 조회)'
    $today = (Get-KstNow).ToString('yyyyMMdd')
    $check = Invoke-Inicis 'GET' "/paycheck?idMerchant=$([uri]::EscapeDataString($mid))&startDtPay=$today&endDtPay=$today" $null
    Write-Reply '잔액 조회' $check
    if ($check.Code -notin 'SD01', 'SD02') { throw 'MID · 키 확인에 실패해 등록은 하지 않았습니다.' }

    Write-Host ''
    Write-Host '본인 명의 계좌 정보를 넣어 주세요.'
    Write-Host '  은행코드: 004 국민 / 088 신한 / 020 우리 / 081 하나 / 011 농협은행 / 003 기업 / 090 카카오뱅크 / 092 토스뱅크 / 089 케이뱅크' -ForegroundColor DarkGray
    $bank = Read-Valid '은행코드(3자리)' { param($v) $v -match '^[0-9]{3}$' -and $v -ne '012' } '숫자 3자리입니다(012 지역농축협은 미지원).'
    $account = Get-Digits (Read-Valid '계좌번호' { param($v) (Get-Digits $v).Length -ge 6 -and (Get-Digits $v).Length -le 20 } '숫자 6 ~ 20자리입니다.')
    $name = Read-Valid '실제 예금주명(통장 그대로)' { param($v) $v -match "^[가-힣A-Za-z0-9 ()&/\-',.·]+$" -and $Utf8.GetByteCount($v) -le 30 } '한글 10자 이하, 특수문자 없이 넣어 주세요.'
    $birth = Get-Digits (Read-Valid '생년월일(예: 19900131)' {
        param($v) $parsed = [DateTime]::MinValue
        [DateTime]::TryParseExact((Get-Digits $v), 'yyyyMMdd', [Globalization.CultureInfo]::InvariantCulture, 'None', [ref]$parsed)
    } '8자리 날짜로 넣어 주세요.')
    $phone = Get-Digits (Read-Valid '휴대폰' { param($v) (Get-Digits $v) -match '^01[0-9]{8,9}$' } '010 으로 시작하는 번호입니다.')
    $email = Read-Valid '이메일' { param($v) $v -match '^[^@\s]+@[^@\s]+\.[^@\s]+$' -and $Utf8.GetByteCount($v) -le 60 } '이메일 형식이 아닙니다.'
    # 실제 서브몰 id(b · c + 숫자)와 겹치지 않는 10자
    $idMall = 'zt' + (Get-KstNow).ToString('MMddHHmm')

    Write-Host ''
    Write-Host "대상 서버   : $BaseUrl"
    Write-Host "테스트 서브몰: $idMall"
    Write-Host "계좌        : $bank ****$($account.Substring($account.Length - 4))"
    Write-Host '돈은 나가지 않지만, 위 서브몰이 이니시스에 남고 API 로 지울 수 없습니다.' -ForegroundColor Yellow
    if ((Read-Host '진행하려면 YES 입력') -cne 'YES') { Write-Host '취소했습니다. 등록하지 않았습니다.'; exit 0 }

    Write-Host ''
    Write-Host '[2/3] 틀린 예금주로 등록'
    $wrong = Invoke-Inicis 'POST' '/upsert' (New-SubMall $WrongHolder 'INS')
    Write-Reply '틀린 예금주' $wrong

    if ($wrong.Code -match '^EH' -or $wrong.Code -in 'EM01', 'EM02', 'EM03', 'EM04', 'EM06') {
        Write-Verdict '판단 불가 — 예금주와 무관한 이유로 거절됨' @('키 · 계약 · 메인몰 · 은행코드 쪽 문제입니다. 위 코드와 메시지를 알려 주세요.') 'Yellow'
        exit 2
    }

    Write-Host ''
    if ($wrong.Code -in 'SA01', 'SA02') {
        Write-Host '[3/3] 맞는 예금주로 정정'
        $right = Invoke-Inicis 'POST' '/upsert' (New-SubMall $name 'UPD')
        Write-Reply '맞는 예금주' $right
        $lines = @('INICIS_PAYOUTS_HOLDER_VERIFIED 는 false 로 두세요. 별도 예금주 조회가 필요합니다.', '등록은 됐으므로 메인몰을 먼저 등록할 필요는 없어 보입니다.')
        if ($right.Code -notin 'SA01', 'SA02') { $lines += "주의: 정정에 실패해 $idMall 에 틀린 예금주가 남았습니다." }
        Write-Verdict '이니시스가 예금주 불일치를 거절하지 않음' $lines 'Red'
        exit 0
    }

    Write-Host '[3/3] 맞는 예금주로 등록(대조군)'
    $right = Invoke-Inicis 'POST' '/upsert' (New-SubMall $name 'INS')
    Write-Reply '맞는 예금주' $right
    if ($right.Code -notin 'SA01', 'SA02') {
        Write-Verdict '판단 불가 — 맞는 예금주도 거절됨' @('이름이 아닌 다른 이유일 수 있습니다. 두 코드와 메시지를 알려 주세요.') 'Yellow'
        exit 2
    }
    if ($wrong.Code -in 'EM07', 'EM50', 'EM51') {
        Write-Verdict "거절된 것으로 보이지만 $($wrong.Code) 는 일시 오류 코드이기도 함" @('1분 뒤 한 번 더 실행해 같은 결과인지 보세요.', '같다면 백엔드가 이 코드를 재시도 대상으로 다루고 있어 코드 수정이 필요합니다.') 'Yellow'
        exit 2
    }
    Write-Verdict "이니시스가 예금주 불일치를 거절함($($wrong.Code))" @('틀린 이름은 거절, 맞는 이름은 등록됐습니다.', 'HOLDER_VERIFIED 를 켜기 전에 위 코드를 알려 주세요. 백엔드가 이 코드를 예금주 불일치로 분류하는지 확인해야 합니다.') 'Green'
} catch {
    Write-Host ''
    Write-Host "[중단] $($_.Exception.Message)" -ForegroundColor Red
    exit 1
} finally {
    if ($http) { $http.Dispose() }
    $key = $null
}
