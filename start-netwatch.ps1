# Windows PowerShell 5.1. Existing NetWatch lab containers only.
[CmdletBinding()]
param([switch]$WithNotifications, [switch]$AppOnly)
$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $PSScriptRoot
if (!(Test-Path .\gradlew.bat)) { throw 'Place this script next to gradlew.bat.' }

function Invoke-NetWatchDocker {
    & docker @args
    if ($LASTEXITCODE -ne 0) { throw "Docker failed: $($args[0]) $($args[1])" }
}
function Read-NetWatchSecret([string]$Key) {
    if (![string]::IsNullOrWhiteSpace([Environment]::GetEnvironmentVariable($Key))) { return }
    $value = Read-Host $Key -AsSecureString
    if (!$value.Length) { throw "Empty value for $Key" }
    [Environment]::SetEnvironmentVariable($Key, [System.Net.NetworkCredential]::new('lab',$value).Password, 'Process')
}
if (!$env:NETWATCH_SNMP_PROFILE_LINUX_USERNAME) { $env:NETWATCH_SNMP_PROFILE_LINUX_USERNAME = 'netwatch' }
Read-NetWatchSecret NETWATCH_SNMP_PROFILE_LINUX_AUTH_PASSWORD
Read-NetWatchSecret NETWATCH_SNMP_PROFILE_LINUX_PRIV_PASSWORD
Read-NetWatchSecret NETWATCH_SNMP_PROFILE_CISCO_COMMUNITY

if (!$AppOnly) {
    $labs = @('netwatch-snmp-lab','netwatch-snmp-v2c-lab')
    $names = @('NetWatch Local Server','SNMP V2C Laboratory')
    foreach ($c in (@('netwatch-postgres','netwatch-mailpit') + $labs)) {
        if ((Invoke-NetWatchDocker inspect -f '{{.State.Running}}' $c) -ne 'true') {
            Invoke-NetWatchDocker start $c
        }
    }
    foreach ($c in @('netwatch-postgres','netwatch-mailpit')) {
        for ($n=0; $n -lt 45; $n++) {
            $state = Invoke-NetWatchDocker inspect -f '{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' $c
            if ($state -in @('healthy','running')) { break }
            Start-Sleep -Seconds 2
        }
        if ($n -eq 45) { throw "$c is not ready" }
    }
    $ips = foreach ($c in $labs) {
        $ip = Invoke-NetWatchDocker inspect -f '{{.NetworkSettings.Networks.bridge.IPAddress}}' $c
        if ($ip -notmatch '^\d+\.\d+\.\d+\.\d+$') { throw "No bridge IPv4 for $c" }
        $ip
    }
    for ($i=0; $i -lt 2; $i++) {
        $c = $labs[$i]
        $localIp = $ips[$i]
        $remoteIp = $ips[1-$i]
        Write-Host "$c  $localIp -> $remoteIp"
        $details = Invoke-NetWatchDocker exec $c sh -c 'if test -e /sys/class/net/vxlan0; then ip -d link show vxlan0; fi'
        if (!$details) {
            Invoke-NetWatchDocker run --rm --network "container:$c" --cap-add NET_ADMIN alpine:3.21 sh -ec "apk add --no-cache iproute2 && ip link add vxlan0 type vxlan id 100 dev eth0 local $localIp remote $remoteIp dstport 4789 && ip link set vxlan0 up"
        } else {
            $info = $details -join ' '
            if (!$info.Contains("remote $remoteIp ") -or !$info.Contains("local $localIp ") -or !$info.Contains('vxlan id 100 ') -or !$info.Contains('dstport 4789')) {
                throw "Unexpected vxlan0 in $c. Left unchanged. Check: docker exec $c ip -d link show vxlan0"
            }
            if ($info -notmatch '<[^>]*\bUP\b') { throw "$c vxlan0 is down. Check the lab before restarting." }
        }
        $processes = Invoke-NetWatchDocker exec $c sh -c 'cat /proc/[0-9]*/comm'
        if (!($processes -match '^\s*snmpd\s*$')) {
            Invoke-NetWatchDocker exec -d $c snmpd -f -Lf /tmp/snmpd.log
        }
        Invoke-NetWatchDocker exec $c sh -ec 'for i in 1 2 3 4 5; do if test -S /var/agentx/master && ss -lun | grep -q :161; then exit 0; fi; sleep 1; done; exit 1'
        if (!($processes -match '^\s*lldpd\s*$')) {
            Invoke-NetWatchDocker exec -d $c sh -c 'exec lldpd -dd -x -I vxlan0 > /tmp/lldpd.log 2>&1'
        }
        Invoke-NetWatchDocker exec $c sh -ec 'for i in 1 2 3 4 5; do if lldpcli show interfaces >/dev/null 2>&1; then exit 0; fi; sleep 1; done; exit 1'
        Invoke-NetWatchDocker exec $c lldpcli configure system interface pattern vxlan0
        ('configure system hostname "' + $names[$i] + '"') | docker exec -i $c lldpcli
        if ($LASTEXITCODE -ne 0) { throw "LLDP hostname failed for $c" }
    }
    foreach ($c in $labs) { Invoke-NetWatchDocker exec $c lldpcli update }
    for ($n=0; $n -lt 12; $n++) {
        $ok = $true
        for ($i=0; $i -lt 2; $i++) {
            $seen = Invoke-NetWatchDocker exec $labs[$i] lldpcli show neighbors ports vxlan0
            if (!(($seen -join ' ').Contains($names[1-$i]))) { $ok = $false }
        }
        if ($ok) { break }
        Start-Sleep -Seconds 3
    }
    if (!$ok) { Write-Warning 'LLDP neighbors not confirmed. Check lldpcli show neighbors on both nodes.' }
    else { Write-Host 'LLDP neighbors confirmed on both nodes.' }
}
$notify = $WithNotifications.IsPresent.ToString().ToLowerInvariant()
$settings = @(
    '--netwatch.scheduler.enabled=true'
    '--netwatch.discovery.scheduler.enabled=true'
    '--netwatch.discovery.scheduler.interval-ms=60000'
    '--netwatch.metrics.scheduler.enabled=true'
    '--netwatch.metrics.scheduler.interval-ms=30000'
    '--netwatch.system-metrics.scheduler.enabled=true'
    '--netwatch.system-metrics.scheduler.interval-ms=60000'
    '--netwatch.trigger.scheduler.enabled=true'
    '--netwatch.trigger.scheduler.interval-ms=5000'
    "--netwatch.notification.scheduler.enabled=$notify"
    '--netwatch.notification.scheduler.interval-ms=5000'
    '--netwatch.security.bootstrap.enabled=false'
)
Write-Host "Starting NetWatch. Notification dispatcher enabled: $notify"
$bootArgs = $settings -join ' '
& .\gradlew.bat bootRun "--args=$bootArgs"
if ($LASTEXITCODE -ne 0) { throw "Gradle exit code $LASTEXITCODE" }
