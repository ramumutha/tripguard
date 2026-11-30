# Reuse an existing Python installation; repair only this project's virtual environment.
param([switch]$InstallDependencies)
$TGRepo=Split-Path -Parent $PSScriptRoot
$TGBackendVenv=Join-Path $TGRepo '.venv'
$TGBackendPython=Join-Path $TGBackendVenv 'Scripts\python.exe'
$TGRequirements=Join-Path $TGRepo 'requirements-dev.txt'
function Test-TGBackendVenv {
    if(-not (Test-Path -LiteralPath $TGBackendPython -PathType Leaf)){return $false}
    $saved=$ErrorActionPreference
    try {
        $ErrorActionPreference='Continue'
        $probe=& $TGBackendPython -c "import sys,os; assert sys.prefix != sys.base_prefix; assert os.path.isfile(sys._base_executable); print('TG_VENV_OK')" 2>&1
        $code=$LASTEXITCODE
        $probe | Write-Host
        return ($code -eq 0 -and @($probe | Where-Object { "$_" -eq 'TG_VENV_OK' }).Count -eq 1)
    } finally {$ErrorActionPreference=$saved}
}
if(-not (Test-TGBackendVenv)){
    if(-not $InstallDependencies){throw 'Project virtual environment missing or invalid. Run with -InstallDependencies to repair.'}
    $candidates=@()
    if($env:TRIPGUARD_PYTHON){$candidates+=@($env:TRIPGUARD_PYTHON)}
    $candidates+=@(Get-Command python,python3 -CommandType Application -All -ErrorAction SilentlyContinue | ForEach-Object {$_.Source})
    $base=$null
    foreach($candidate in @($candidates | Select-Object -Unique)){
        if(-not (Test-Path -LiteralPath $candidate -PathType Leaf)){continue}
        if($candidate.StartsWith($TGBackendVenv+'\',[StringComparison]::OrdinalIgnoreCase)){continue}
        $saved=$ErrorActionPreference
        try{
            $ErrorActionPreference='Continue'
            $result=& $candidate -c "import sys,venv,ensurepip; assert sys.version_info >= (3,10); assert sys.prefix == sys.base_prefix; print(sys.executable)" 2>&1
            $exit=$LASTEXITCODE
        }finally{$ErrorActionPreference=$saved}
        if($exit -eq 0){
            $resolved=("$($result | Select-Object -Last 1)").Trim()
            if(Test-Path -LiteralPath $resolved -PathType Leaf){$base=$resolved;break}
        }
        Write-Host "PYTHON_CANDIDATE_REJECTED=$candidate"
    }
    if(-not $base){throw 'No working base Python found. Set session variable TRIPGUARD_PYTHON to the existing D: python.exe path. No environment changed.'}
    Write-Host "BASE_PYTHON=$base"
    & $base --version
    if($LASTEXITCODE -ne 0){throw 'Base Python validation failed'}
    $backup=$null
    if(Test-Path -LiteralPath $TGBackendVenv){
        $backupRoot=Join-Path 'D:\Projects\tripguard-api-evidence' 'BackendVenvBackups'
        New-Item -ItemType Directory -Force $backupRoot | Out-Null
        $backup=Join-Path $backupRoot ("venv-"+(Get-Date -Format 'yyyyMMdd-HHmmss')+"-"+[Guid]::NewGuid().ToString('N'))
        Move-Item -LiteralPath $TGBackendVenv -Destination $backup
        Write-Host "OLD_VENV_BACKUP=$backup"
    }
    & $base -m venv $TGBackendVenv
    if($LASTEXITCODE -ne 0 -or -not (Test-TGBackendVenv)){throw "Project venv creation failed. Old environment preserved at: $backup"}
    Write-Host 'BACKEND_VENV_REBUILT=PASS'
}
Write-Host "BACKEND_PYTHON=$TGBackendPython"
& $TGBackendPython --version
if($LASTEXITCODE -ne 0){throw 'Virtual environment interpreter failed'}
$hash=(Get-FileHash $TGRequirements -Algorithm SHA256).Hash + ':' + (Get-FileHash (Join-Path $TGRepo 'requirements.txt') -Algorithm SHA256).Hash
$marker=Join-Path $TGBackendVenv 'tripguard-requirements.sha256'
$previousHash=if(Test-Path -LiteralPath $marker){(Get-Content -LiteralPath $marker -Raw).Trim()}else{''}
if($previousHash -ne $hash){
    if(-not $InstallDependencies){throw 'Dependency manifest changed or not initialized; use -InstallDependencies'}
    & $TGBackendPython -m pip --version
    if($LASTEXITCODE -ne 0){throw 'pip unavailable in project environment'}
    & $TGBackendPython -m pip install --disable-pip-version-check --only-binary=:all: -r $TGRequirements
    if($LASTEXITCODE -ne 0){throw 'Project dependency installation failed; inspect resolver output. No global Python change.'}
}
& $TGBackendPython -m pip check
if($LASTEXITCODE -ne 0){throw 'Project dependency consistency check failed'}
& $TGBackendPython -c "import fastapi,httpx,pydantic,uvicorn,multipart; print('BACKEND_DEPENDENCIES=PASS')"
if($LASTEXITCODE -ne 0){throw 'Backend imports failed'}
Set-Content -LiteralPath $marker -Value $hash -Encoding ASCII
Write-Host 'TRIPGUARD_BACKEND_ENVIRONMENT=PASS'
