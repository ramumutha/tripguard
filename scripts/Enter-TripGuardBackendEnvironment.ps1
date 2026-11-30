# Dot-source from a backend validation script. Never install a global interpreter or packages.
param([switch]$InstallDependencies)
$TGRepo=Split-Path -Parent $PSScriptRoot
$TGBackendVenv=Join-Path $TGRepo '.venv'
$TGBackendPython=Join-Path $TGBackendVenv 'Scripts\python.exe'
$TGRequirements=Join-Path $TGRepo 'requirements-dev.txt'
if(-not (Test-Path -LiteralPath $TGBackendPython)){
    if(-not $InstallDependencies){throw 'Project .venv missing. Run with -InstallDependencies once.'}
    if(Test-Path -LiteralPath $TGBackendVenv){throw 'Existing .venv is incomplete; inspect it without deletion.'}
    $base=Get-Command python -CommandType Application -ErrorAction Stop
    Write-Host "BASE_PYTHON=$($base.Source)"
    & $base.Source -c "import sys,venv; print(sys.executable,sys.version); assert sys.version_info >= (3,10)"
    if($LASTEXITCODE -ne 0){throw 'Existing Python does not satisfy backend minimum'}
    & $base.Source -m venv $TGBackendVenv
    if($LASTEXITCODE -ne 0 -or -not (Test-Path -LiteralPath $TGBackendPython)){throw 'Project venv creation failed; no global install attempted'}
}
Write-Host "BACKEND_PYTHON=$TGBackendPython"
& $TGBackendPython -c "import sys; print(sys.version); assert sys.prefix != sys.base_prefix"
if($LASTEXITCODE -ne 0){throw 'Interpreter is not a virtual environment'}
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
