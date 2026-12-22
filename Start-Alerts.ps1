# Run from the Cassandra-Lite repository root in Windows PowerShell.
$ErrorActionPreference = 'Stop'
if (!(Test-Path -LiteralPath '.\compose.yaml') -or !(Test-Path -LiteralPath '.\src\main\resources\application-alertmail.properties')) {
    throw 'Open PowerShell in the Cassandra-Lite dashboard-email project folder first.'
}
function Read-AlertAddress([string]$Label) {
    while ($true) {
        $address = (Read-Host $Label).Trim()
        if ($address -match '^[a-zA-Z0-9_+%-]+(?:[.][a-zA-Z0-9_+%-]+)*@[a-zA-Z0-9-]+(?:[.][a-zA-Z0-9-]+)+$') {
            return $address
        }
        Write-Host 'Enter one email address, for example demo@example.org.'
    }
}
Write-Host '1  Local test inbox only (default). No external email.'
Write-Host '2  Real delivery via an approved SMTP account with STARTTLS.'
$choice = (Read-Host 'Select 1 or 2').Trim()
if ($choice -notin @('','1','2')) { throw 'Choose 1 or 2.' }
$real = $choice -eq '2'
$recipient = Read-AlertAddress 'Send future alert and recovery notifications to'
$names = @('CL_RECIPIENT','CL_SENDER','CL_HOST','CL_PORT','CL_USER','CL_PASSWORD')
$previous = @{}
foreach ($key in $names) { $previous[$key] = [Environment]::GetEnvironmentVariable($key,'Process') }
try {
    $env:CL_RECIPIENT = $recipient
    if ($real) {
        $env:CL_SENDER = Read-AlertAddress 'Approved sender email'
        $env:CL_HOST = (Read-Host 'SMTP hostname from your email provider').Trim()
        if ($env:CL_HOST -notmatch '^[a-zA-Z0-9.-]+$') { throw 'Enter only the SMTP hostname.' }
        $env:CL_PORT = (Read-Host 'STARTTLS port [587]').Trim()
        if (!$env:CL_PORT) { $env:CL_PORT = '587' }
        if ($env:CL_PORT -notmatch '^[0-9]{1,5}$' -or [int]$env:CL_PORT -lt 1 -or [int]$env:CL_PORT -gt 65535) { throw 'Invalid port.' }
        $env:CL_USER = (Read-Host 'SMTP username [sender email]').Trim()
        if (!$env:CL_USER) { $env:CL_USER = $env:CL_SENDER }
        Write-Host "Real alerts will go to $recipient. Docker admins can inspect container environment variables."
        if ((Read-Host 'Type SEND to enable real delivery') -cne 'SEND') { return }
        $secret = Read-Host 'SMTP app password' -AsSecureString
        if (!$secret.Length) { throw 'Missing SMTP password.' }
        $env:CL_PASSWORD = [System.Net.NetworkCredential]::new('', $secret).Password
        $secret.Dispose()
        $overlay = @'
services:
  monitor-node-1:
    environment:
      SPRING_PROFILES_ACTIVE: alertmail
      ALERT_TO: ${CL_RECIPIENT:?missing recipient}
      ALERT_FROM: ${CL_SENDER:?missing sender}
      SMTP_HOST: ${CL_HOST:?missing host}
      SMTP_PORT: ${CL_PORT:?missing port}
      SMTP_USERNAME: ${CL_USER:?missing username}
      SMTP_PASSWORD: ${CL_PASSWORD:?missing password}
'@
    } else {
        $overlay = @'
services:
  mailpit:
    image: axllent/mailpit:v1.27.4
    ports:
      - "127.0.0.1:8025:8025"
  monitor-node-1:
    depends_on:
      mailpit:
        condition: service_started
    environment:
      MONITOR_EMAIL_ENABLED: "true"
      MONITOR_EMAIL_TO: ${CL_RECIPIENT:?missing recipient}
      MONITOR_EMAIL_FROM: monitor@example.org
      SPRING_MAIL_HOST: mailpit
      SPRING_MAIL_PORT: "1025"
'@
    }
    $overlay | docker compose -f compose.yaml -f - up -d --wait --wait-timeout 240 monitor-node-1
    if ($LASTEXITCODE -ne 0) { throw 'Startup failed. Check docker compose ps -a and Docker Desktop.' }
    Write-Host 'Dashboard: http://localhost:8081'
    if (!$real) { Write-Host 'Local inbox: http://localhost:8025 (no internet delivery)' }
    Write-Host "Future alert transitions for monitor-node-1 will target $recipient. Starting the app does not send a test message."
} finally {
    foreach ($key in $names) { [Environment]::SetEnvironmentVariable($key,$previous[$key],'Process') }
}
