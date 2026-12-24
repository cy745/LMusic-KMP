param([Parameter(Mandatory)][string]$Version)
$ErrorActionPreference = 'Stop'
python -B -X utf8 "$PSScriptRoot/changelog.py" --prepare $Version
if ($LASTEXITCODE) { throw 'CHANGELOG validation failed' }
