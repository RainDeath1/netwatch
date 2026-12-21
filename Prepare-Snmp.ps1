# Windows PowerShell 5.1 or PowerShell 7. No deletion and no container restarts.
$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $PSScriptRoot
function Invoke-NwDocker {
    & docker @args
    if ($LASTEXITCODE -ne 0) { throw "Docker failed ($LASTEXITCODE). Stop here." }
}
$agents = [ordered]@{'v3'='netwatch-snmp-lab';'v2c'='netwatch-snmp-v2c-lab'}
$paths = [ordered]@{'config'='/etc/snmp';'state'='/var/lib/snmp'}
$base = 'debian:bookworm-slim'
$composeFiles = @('-f','compose.yaml','-f','compose.override.yaml','-f','compose.snmp.yaml')
Invoke-NwDocker compose @composeFiles config --quiet
Invoke-NwDocker compose @composeFiles config --services
Write-Host 'Existing Docker subnets:'
$nets = @(Invoke-NwDocker network ls -q)
Invoke-NwDocker network inspect --format '{{.Name}} {{range .IPAM.Config}}{{.Subnet}} {{end}}' @nets
$existing = @(Invoke-NwDocker volume ls -q)
foreach ($key in $agents.Keys) {
    $source = $agents[$key]
    $running = Invoke-NwDocker inspect --format '{{.State.Running}}' $source
    if ($running -ne 'true') { throw "$source is stopped" }
    foreach ($kind in $paths.Keys) {
        $name = "nw242_${key}_$kind"
        if ($existing -contains $name) { throw "Volume $name exists. No overwrite. Check previous import." }
        Invoke-NwDocker exec $source test -s "$($paths[$kind])/snmpd.conf"
    }
    Write-Host "$source - active directive names only:"
    $lines = @(Invoke-NwDocker exec $source cat /etc/snmp/snmpd.conf)
    foreach ($line in $lines) {
        if ($line -match '^\s*(agentaddress|rouser|rocommunity|rwuser|rwcommunity|view|includeDir|sysLocation|sysContact|createUser|access|group|com2sec)\b') {
            $directive = $Matches[1]
            if ($directive -eq 'agentaddress') {
                if ($line -match '^\s*agentaddress\s+udp:(0\.0\.0\.0:)?161\s*(#.*)?$') {
                    Write-Host 'agentaddress UDP wildcard 161'
                } else { Write-Host 'agentaddress CHECK BINDING LOCALLY' }
            } else { Write-Host $directive }
        }
    }
    Remove-Variable lines,line -ErrorAction SilentlyContinue
}
Write-Host 'Current check mapping:'
$sql = 'SELECT c.id,c.device_id,d.host,c.check_type,c.port,c.enabled,s.version FROM monitoring_checks c JOIN devices d ON d.id=c.device_id LEFT JOIN snmp_profiles s ON s.device_id=d.id WHERE c.id IN (9,11,12,13,14,15) ORDER BY c.id'
Invoke-NwDocker exec netwatch-postgres psql -X -v ON_ERROR_STOP=1 -U netwatch -d netwatch_db -c $sql
Write-Host 'SNMP settings inside app (presence only):'
foreach ($suffix in 'LINUX_USERNAME','LINUX_AUTH_PASSWORD','LINUX_PRIV_PASSWORD','CISCO_COMMUNITY') {
    $varName = "NETWATCH_SNMP_PROFILE_$suffix"
    & docker compose -f compose.yaml -f compose.override.yaml exec -T app sh -c ('printenv ' + $varName + ' | grep -q .')
    if ($LASTEXITCODE -eq 0) { Write-Host "$suffix SET" } else { Write-Host "$suffix MISSING OR UNAVAILABLE" }
}
# Verify the local helper image before creating volumes.
Invoke-NwDocker run --rm --network none $base sh -c 'command -v tar && command -v sha256sum'
foreach ($key in $agents.Keys) {
    $source = $agents[$key]
    foreach ($kind in $paths.Keys) {
        $path = $paths[$kind]
        $name = "nw242_${key}_$kind"
        $before = (Invoke-NwDocker exec $source sha256sum "$path/snmpd.conf").Split(' ')[0]
        Invoke-NwDocker volume create $name | Out-Null
        # cmd.exe keeps the tar stream binary on Windows PowerShell 5.1.
        $pipe = "docker exec $source tar -C $path -cf - . | docker run --rm -i --network none -v ${name}:/out $base tar -C /out -xpf -"
        & cmd.exe /d /c $pipe
        if ($LASTEXITCODE -ne 0) { throw "Copy failed: $name" }
        $copy = (Invoke-NwDocker run --rm --network none -v "${name}:/out:ro" $base sha256sum /out/snmpd.conf).Split(' ')[0]
        $after = (Invoke-NwDocker exec $source sha256sum "$path/snmpd.conf").Split(' ')[0]
        if ($before -ne $copy -or $after -ne $copy) { throw "File changed or mismatch in $name. Do not switch." }
        Write-Host "$name : snmpd.conf OK"
    }
}
Write-Host '4 files verified. Old containers still running. Do not start the copies yet.'
