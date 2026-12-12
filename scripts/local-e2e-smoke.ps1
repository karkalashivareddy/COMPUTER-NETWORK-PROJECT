param(
    [uri] $WebOrigin = 'http://127.0.0.1:25180',
    [uri] $MlOrigin = 'http://127.0.0.1:28000',
    [uri] $ClickHouseOrigin = 'http://127.0.0.1:28123',
    [string] $AdminEmail = 'admin@netsentinel.local',
    [string] $AdminPassword = $env:NETSENTINEL_BOOTSTRAP_ADMIN_PASSWORD,
    [string] $AnalystEmail = 'analyst@netsentinel.local',
    [string] $AnalystPassword = $env:NETSENTINEL_BOOTSTRAP_ADMIN_PASSWORD,
    [string] $ClickHousePassword = $env:CLICKHOUSE_PASSWORD,
    [string] $RestartBackendContainerName = '',
    [string] $EvidencePath = ''
)

$ErrorActionPreference = 'Stop'
$checks = New-Object System.Collections.Generic.List[string]

foreach ($origin in @($WebOrigin, $MlOrigin, $ClickHouseOrigin)) {
    if (-not $origin.IsLoopback) {
        throw 'This smoke script only accepts loopback service origins.'
    }
}
if ([string]::IsNullOrWhiteSpace($AdminPassword) -or [string]::IsNullOrWhiteSpace($ClickHousePassword)) {
    throw 'Provide the isolated test credentials through environment variables.'
}
if ($RestartBackendContainerName -and $RestartBackendContainerName -notmatch '^netsentinel-rc-[a-z0-9-]+-backend-1$') {
    throw 'Refusing to restart a container outside the isolated netsentinel-rc project.'
}

function Get-HttpFailureStatus([System.Management.Automation.ErrorRecord] $ErrorRecord) {
    if ($ErrorRecord.Exception.Response) {
        return [int] $ErrorRecord.Exception.Response.StatusCode
    }
    if ($ErrorRecord.Exception.Message -match '\((\d{3})\)') {
        return [int] $Matches[1]
    }
    return 0
}

function New-AuthenticatedSession([uri] $Origin, [string] $Email, [string] $Password) {
    $session = New-Object Microsoft.PowerShell.Commands.WebRequestSession
    $csrf = Invoke-RestMethod -Uri ([uri]::new($Origin, '/api/v1/auth/csrf')) `
        -Method Get -WebSession $session -TimeoutSec 15
    $headers = @{}
    $headers[[string] $csrf.headerName] = [string] $csrf.token
    $body = ConvertTo-Json -InputObject @{ email = $Email; password = $Password } -Compress
    $identity = Invoke-RestMethod -Uri ([uri]::new($Origin, '/api/v1/auth/login')) `
        -Method Post -WebSession $session -Headers $headers -ContentType 'application/json' `
        -Body $body -TimeoutSec 20
    if (-not $identity.authenticated) {
        throw "Authentication failed for $Email."
    }
    return @{ WebSession = $session; Headers = $headers; Identity = $identity }
}

$null = Invoke-WebRequest -Uri $WebOrigin -UseBasicParsing -TimeoutSec 15
$null = Invoke-WebRequest -Uri ([uri]::new($WebOrigin, '/login')) -UseBasicParsing -TimeoutSec 15
$null = Invoke-WebRequest -Uri ([uri]::new($WebOrigin, '/healthz')) -UseBasicParsing -TimeoutSec 15
$checks.Add('web home/login/healthz: PASS (HTTP 200)')

$unauthorized = $false
try {
    $null = Invoke-WebRequest -Uri ([uri]::new($WebOrigin, '/api/v1/topology/state')) `
        -UseBasicParsing -TimeoutSec 15
} catch {
    $unauthorized = (Get-HttpFailureStatus $_) -eq 401
}
if (-not $unauthorized) {
    throw 'Unauthenticated topology access did not return HTTP 401.'
}
$checks.Add('unauthenticated API: PASS (HTTP 401)')

$admin = New-AuthenticatedSession $WebOrigin $AdminEmail $AdminPassword
$checks.Add("admin CSRF/session login: PASS (roles=$($admin.Identity.roles -join ','))")
$topology = Invoke-RestMethod -Uri ([uri]::new($WebOrigin, '/api/v1/topology/state')) `
    -WebSession $admin.WebSession -TimeoutSec 20
if ([int] $topology.expectedDevices -lt 1) {
    throw 'Neo4j-backed declared topology is empty.'
}
$checks.Add("Neo4j topology API: PASS (devices=$($topology.expectedDevices), links=$($topology.links), mode=$($topology.sourceMode))")

$eventId = 'rc-e2e-' + [guid]::NewGuid().ToString('N')
$event = @{
    eventId = $eventId
    sourceId = 'caller-controlled'
    deviceId = 'dev-edge-r1'
    interfaceId = 'if-edge-r1-eth1'
    rawMessage = 'Isolated release integration REPLAY event'
    observedAt = [DateTime]::UtcNow.ToString('o')
    category = 'ROUTING'
    protocol = 'OSPF'
    severity = 'WARNING'
    eventType = 'E2E_REPLAY_VALIDATION'
    message = 'Isolated REPLAY integration check'
    correlationId = $eventId
    attributes = @{ testRun = 'compose-e2e'; mode = 'REPLAY' }
    facility = 'LOCAL0'
    priority = 12
}
$payload = ConvertTo-Json -InputObject @{
    events = @($event)
    provenance = 'CALLER_FORGED'
    mode = 'REPLAY'
    experimentId = 'forged-run'
} -Depth 8 -Compress

# Windows PowerShell 5.1 carries explicitly supplied request headers in its web session.
# Remove the CSRF header from that session to ensure this negative case truly omits it.
$csrfHeaderName = [string] ($admin.Headers.Keys | Select-Object -First 1)
$admin.WebSession.Headers.Remove($csrfHeaderName) | Out-Null
$csrfDenied = $false
$csrfFailureStatus = 0
try {
    $null = Invoke-WebRequest -Uri ([uri]::new($WebOrigin, '/api/v1/telemetry/events')) `
        -Method Post -WebSession $admin.WebSession -ContentType 'application/json' `
        -Body $payload -TimeoutSec 20
} catch {
    $csrfFailureStatus = Get-HttpFailureStatus $_
    $csrfDenied = $csrfFailureStatus -eq 403
}
if (-not $csrfDenied) {
    throw "Telemetry mutation without a CSRF header returned unexpected HTTP $csrfFailureStatus."
}
$checks.Add('mutation without CSRF: PASS (HTTP 403)')

$ingest = Invoke-RestMethod -Uri ([uri]::new($WebOrigin, '/api/v1/telemetry/events')) `
    -Method Post -WebSession $admin.WebSession -Headers $admin.Headers `
    -ContentType 'application/json' -Body $payload -TimeoutSec 20
if ([int] $ingest.accepted -ne 1 -or $ingest.mode -ne 'REPLAY') {
    throw 'The isolated REPLAY ingest did not accept exactly one event with REPLAY provenance.'
}
$checks.Add('authenticated telemetry ingest: PASS (one REPLAY event accepted)')

$analyst = New-AuthenticatedSession $WebOrigin $AnalystEmail $AnalystPassword
$roleDenied = $false
try {
    $null = Invoke-WebRequest -Uri ([uri]::new($WebOrigin, '/api/v1/telemetry/events')) `
        -Method Post -WebSession $analyst.WebSession -Headers $analyst.Headers `
        -ContentType 'application/json' -Body $payload -TimeoutSec 20
} catch {
    $roleDenied = (Get-HttpFailureStatus $_) -eq 403
}
if (-not $roleDenied) {
    throw 'ANALYST was able to mutate telemetry or received an unexpected response.'
}
$checks.Add('ANALYST mutation denial: PASS (HTTP 403)')

$query = 'mode=REPLAY&eventType=E2E_REPLAY_VALIDATION&limit=10&page=0'
$page = Invoke-RestMethod -Uri ([uri]::new($WebOrigin, "/api/v1/telemetry/events?$query")) `
    -WebSession $admin.WebSession -TimeoutSec 20
if (@($page.items | Where-Object { $_.eventId -eq $eventId }).Count -lt 1) {
    throw 'The REPLAY event was not returned by the application telemetry query.'
}
$checks.Add('ClickHouse-backed telemetry API readback: PASS')

$basic = [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes("netsentinel:$ClickHousePassword"))
$clickHeaders = @{ Authorization = "Basic $basic" }
foreach ($table in @('raw_logs', 'normalized_events')) {
    $sql = "SELECT count() FROM netsentinel.$table FINAL WHERE event_id = '$eventId'"
    $uri = $ClickHouseOrigin.GetLeftPart([System.UriPartial]::Authority) + '/?query=' + [uri]::EscapeDataString($sql)
    $count = (Invoke-WebRequest -Uri $uri -Headers $clickHeaders -UseBasicParsing -TimeoutSec 20).Content.Trim()
    if ($count -ne '1') {
        throw "ClickHouse table $table did not contain exactly one isolated REPLAY record."
    }
}
$checks.Add('ClickHouse raw and normalized persistence: PASS (one row each)')

$ready = Invoke-RestMethod -Uri ([uri]::new($MlOrigin, '/api/v1/ready')) -TimeoutSec 15
$models = Invoke-RestMethod -Uri ([uri]::new($MlOrigin, '/api/v1/models')) -TimeoutSec 15
if (@($models.models).Count -lt 1) {
    throw 'The ML model registry is empty.'
}
$prediction = Invoke-RestMethod -Uri ([uri]::new($MlOrigin, '/api/v1/predict')) `
    -Method Post -ContentType 'application/json' -TimeoutSec 25 -Body (ConvertTo-Json -Compress -Depth 6 -InputObject @{
        episode_id = 'rc-e2e-replay'
        log_messages = @('OSPF neighbor adjacency changed to down')
        recent_events = @()
        topology_context = @{ nodes_total = [int] $topology.expectedDevices; links_total = [int] $topology.links }
    })
if (-not $prediction.model_version) {
    throw 'ML inference returned no model version.'
}
$checks.Add("ML ready/inference: PASS (ready=$($ready.status), models=$(@($models.models).Count), class=$($prediction.predicted_class), unknown=$($prediction.unknown))")

if ($RestartBackendContainerName) {
    $null = docker restart $RestartBackendContainerName
    if ($LASTEXITCODE -ne 0) { throw 'Could not restart the explicitly isolated backend container.' }
    $healthy = $false
    for ($attempt = 0; $attempt -lt 60; $attempt++) {
        $state = docker inspect $RestartBackendContainerName --format '{{.State.Health.Status}}' 2>$null
        if ($state -eq 'healthy') { $healthy = $true; break }
        Start-Sleep -Seconds 2
    }
    if (-not $healthy) { throw 'The isolated backend failed to return to healthy after restart.' }
    $admin = New-AuthenticatedSession $WebOrigin $AdminEmail $AdminPassword
    $page = Invoke-RestMethod -Uri ([uri]::new($WebOrigin, "/api/v1/telemetry/events?$query")) `
        -WebSession $admin.WebSession -TimeoutSec 20
    if (@($page.items | Where-Object { $_.eventId -eq $eventId }).Count -lt 1) {
        throw 'The REPLAY event disappeared after restarting the backend.'
    }
    $checks.Add('isolated backend restart and persisted readback: PASS')
}

$checks | ForEach-Object { Write-Output "[PASS] $_" }
Write-Output "[PASS] event_id=$eventId (mode=REPLAY; isolated test event)"

if ($EvidencePath) {
    $record = @{
        timestamp_utc = [DateTime]::UtcNow.ToString('o')
        web_origin = [string] $WebOrigin
        ml_origin = [string] $MlOrigin
        clickhouse_origin = [string] $ClickHouseOrigin
        event_id = $eventId
        data_mode = 'REPLAY'
        checks = @($checks)
        secrets_recorded = $false
    }
    $parent = Split-Path -Parent $EvidencePath
    if ($parent) { New-Item -ItemType Directory -Path $parent -Force | Out-Null }
    $record | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath $EvidencePath -Encoding utf8
}
