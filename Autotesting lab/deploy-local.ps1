#Requires -Version 5.1
[CmdletBinding(DefaultParameterSetName = 'Deploy')]
param(
    [Parameter(ParameterSetName = 'Deploy')]
    [switch] $Offline,
    [Parameter(ParameterSetName = 'Deploy')]
    [switch] $BrowserTests,
    [Parameter(Mandatory, ParameterSetName = 'Stop')]
    [switch] $Stop
)

$ErrorActionPreference = 'Stop'
$deploymentDirectory = Join-Path $PSScriptRoot 'deployment'
$statePath = Join-Path $deploymentDirectory 'current.json'

function Stop-DeploymentProcess($deployment) {
    if ($null -eq $deployment) {
        return
    }
    $process = Get-Process -Id $deployment.ProcessId -ErrorAction SilentlyContinue
    if ($process -and $process.StartTime.ToUniversalTime().Ticks.ToString() -eq $deployment.StartTicks) {
        Stop-Process -InputObject $process
    }
}

function Wait-ForDeployment($process, $logPath) {
    $deadline = [DateTime]::UtcNow.AddSeconds(45)
    $appUrl = $null
    do {
        if ($process.HasExited) {
            throw "The server exited with code $($process.ExitCode)."
        }
        if (-not $appUrl) {
            $portLine = Select-String -LiteralPath $logPath -Pattern 'Tomcat started on port ([0-9]+)' |
                Select-Object -Last 1
            if ($portLine) {
                $appUrl = 'http://127.0.0.1:' + $portLine.Matches[0].Groups[1].Value
            }
        }
        if ($appUrl) {
            try {
                $equipment = Invoke-RestMethod "$appUrl/api/equipment" -TimeoutSec 2
                $page = Invoke-WebRequest "$appUrl/" -UseBasicParsing -TimeoutSec 2
                if ($equipment.id -contains 'oscilloscope' -and
                    $page.Content -match '<title>Lab Equipment Booking</title>') {
                    return $appUrl
                }
            } catch {
                Write-Verbose $_.Exception.Message
            }
        }
        Start-Sleep -Milliseconds 400
    } while ([DateTime]::UtcNow -lt $deadline)
    throw 'The deployed UI and equipment API did not pass the smoke checks.'
}

New-Item -ItemType Directory -Path $deploymentDirectory -Force | Out-Null
try {
    $pipelineLock = [IO.File]::Open(
        (Join-Path $deploymentDirectory 'pipeline.lock'),
        [IO.FileMode]::OpenOrCreate, [IO.FileAccess]::ReadWrite, [IO.FileShare]::None)
} catch {
    throw "Could not lock the deployment directory. $($_.Exception.Message)"
}

$candidate = $null
$published = $false
try {
    $previous = $null
    if (Test-Path -LiteralPath $statePath) {
        $previous = Get-Content -LiteralPath $statePath -Raw | ConvertFrom-Json
    }
    if ($Stop) {
        Stop-DeploymentProcess $previous
        if ($previous) {
            Remove-Item -LiteralPath $statePath
        }
        Write-Host 'Lab 10 deployment stopped.'
        return
    }

    $java = if ($env:JAVA_HOME) {
        Join-Path $env:JAVA_HOME 'bin/java.exe'
    } else {
        (Get-Command java.exe).Source
    }
    if (-not (Test-Path -LiteralPath $java -PathType Leaf)) {
        throw 'Set JAVA_HOME to the path of an installed JDK 17 or newer.'
    }

    $releaseId = '{0}-{1}' -f (Get-Date -Format 'yyyyMMdd-HHmmss'), [guid]::NewGuid().ToString('N').Substring(0, 8)
    $buildPath = "target/lab10-build/$releaseId"
    $mavenArguments = @('-B', '-ntp', "-Dbooking.build.directory=$buildPath")
    if ($Offline) { $mavenArguments += '-o' }
    if ($BrowserTests) { $mavenArguments += '-Pbrowser' }
    $mavenArguments += 'verify'

    Write-Host '[1/3] Build, test, and package'
    Push-Location -LiteralPath $PSScriptRoot
    try {
        & .\mvnw.cmd @mavenArguments
        if ($LASTEXITCODE -ne 0) {
            throw "Maven verify failed (exit code $LASTEXITCODE). Deployment skipped."
        }
    } finally {
        Pop-Location
    }

    Write-Host '[2/3] Deploy the executable JAR'
    $artifacts = @(Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot $buildPath) -File -Filter '*.jar')
    if ($artifacts.Count -ne 1) {
        throw "Expected one executable JAR in $buildPath."
    }
    $releasePath = Join-Path $deploymentDirectory "releases/$releaseId"
    New-Item -ItemType Directory -Path $releasePath | Out-Null
    Copy-Item -LiteralPath $artifacts[0].FullName -Destination (Join-Path $releasePath 'booking.jar')
    $logPath = Join-Path $releasePath 'server.log'
    $candidate = Start-Process -FilePath $java -WorkingDirectory $releasePath `
        -ArgumentList '-jar', 'booking.jar', '--server.address=127.0.0.1', '--server.port=0' `
        -RedirectStandardOutput $logPath -RedirectStandardError (Join-Path $releasePath 'server-error.log') `
        -WindowStyle Hidden -PassThru

    Write-Host '[3/3] Verify the booking page and equipment API'
    try {
        $appUrl = Wait-ForDeployment $candidate $logPath
    } catch {
        throw "$($_.Exception.Message) See the logs in $releasePath."
    }
    $deployment = [ordered]@{
        Release = $releaseId
        Url = $appUrl
        ProcessId = $candidate.Id
        StartTicks = $candidate.StartTime.ToUniversalTime().Ticks.ToString()
    }
    $pendingStatePath = Join-Path $deploymentDirectory 'current.pending.json'
    $deployment | ConvertTo-Json | Set-Content -LiteralPath $pendingStatePath -Encoding UTF8
    if (Test-Path -LiteralPath $statePath) {
        [IO.File]::Replace($pendingStatePath, $statePath, [NullString]::Value)
    } else {
        [IO.File]::Move($pendingStatePath, $statePath)
    }
    $published = $true
    Stop-DeploymentProcess $previous
    Write-Host "Deployment successful. Open $appUrl"
    Write-Host "Release: $releasePath"
    Write-Host "Maven test reports: $buildPath/surefire-reports"
} finally {
    try {
        if ($candidate -and -not $published -and -not $candidate.HasExited) {
            Stop-Process -InputObject $candidate
        }
    } finally {
        $pipelineLock.Dispose()
    }
}
