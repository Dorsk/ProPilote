param([switch]$SkipBuild)
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..')).Path
$backend = Join-Path $root 'backend'
$pidFile = Join-Path $backend '.backend.pid'
$jar = Join-Path $backend 'target/backend-0.1.0.jar'
$maven = 'C:\apache-maven-3.10.3\bin\mvn.cmd'
$java = 'C:\Program Files\Amazon Corretto\jdk25.0.5_1\bin\java.exe'
$jdk = 'C:\Program Files\Amazon Corretto\jdk25.0.5_1'
if (-not (Test-Path -LiteralPath $maven) -or -not (Test-Path -LiteralPath $java)) { throw 'Maven or Java executable missing' }
if (Test-Path -LiteralPath $pidFile) {
    $backendPid = [int](Get-Content -LiteralPath $pidFile -Raw)
    $running = Get-CimInstance Win32_Process -Filter "ProcessId=$backendPid"
    if ($running) {
        if ($running.CommandLine -notlike '*backend-0.1.0.jar*') { throw 'Saved PID does not match the ProPilote backend' }
        Stop-Process -Id $backendPid -Force
        Start-Sleep -Milliseconds 500
    }
}
if (-not $SkipBuild) {
    $env:JAVA_HOME = $jdk
    Push-Location $backend
    try { & $maven package -q; if ($LASTEXITCODE -ne 0) { throw 'Maven package failed' } }
    finally { Pop-Location }
}
if (-not (Test-Path -LiteralPath $jar)) { throw 'Backend JAR missing' }
$config = @{}
Get-Content -LiteralPath (Join-Path $root '.env') | ForEach-Object {
    if ($_ -match '^([^#=]+)=(.*)$') { $config[$matches[1]] = $matches[2] }
}
$logs = Join-Path $backend 'logs'
New-Item -ItemType Directory -Force -Path $logs | Out-Null
$environment = @{
    DB_URL=$config['DB_URL']; DB_USER=$config['DB_USER']; DB_PASSWORD=$config['DB_PASSWORD'];
    JWT_SECRET=$config['JWT_SECRET']; FRONTEND_ORIGIN=$config['FRONTEND_ORIGIN'];
    COOKIE_SECURE=$config['COOKIE_SECURE']; AI_MODE=$config['AI_MODE']; UPLOAD_DIR=$config['UPLOAD_DIR']
}
# E-mails facultatifs : variables SPRING_MAIL_* et MAIL_FROM du .env.
foreach ($key in $config.Keys) { if ($key -like 'SPRING_MAIL_*' -or $key -like 'SMS_*' -or $key -like 'GOOGLE_CLIENT_*' -or $key -like 'MICROSOFT_CLIENT_*' -or $key -like 'STRIPE_*' -or $key -eq 'PLATFORM_ADMIN_EMAILS' -or $key -eq 'MAIL_FROM') { $environment[$key] = $config[$key] } }
$process = Start-Process -FilePath $java -ArgumentList @('-jar', $jar) -WorkingDirectory $backend -Environment $environment -WindowStyle Hidden -RedirectStandardOutput (Join-Path $logs 'backend.out.log') -RedirectStandardError (Join-Path $logs 'backend.err.log') -PassThru
$process.Id | Set-Content -LiteralPath $pidFile
for ($attempt=0; $attempt -lt 40; $attempt++) {
    try {
        if ((Invoke-RestMethod -Uri 'http://localhost:8080/actuator/health' -TimeoutSec 2).status -eq 'UP') {
            Write-Output "Backend UP (PID $($process.Id)) at http://localhost:8080"
            exit 0
        }
    } catch { }
    Start-Sleep -Milliseconds 500
}
throw "Backend did not become healthy. See $logs"
