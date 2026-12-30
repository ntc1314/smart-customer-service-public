$p = $args[0]
$b = [IO.File]::ReadAllBytes($p)
Write-Output ('Size=' + $b.Length)
$validBom = ($b[0] -eq 0xEF -and $b[1] -eq 0xBB -and $b[2] -eq 0xBF)
Write-Output ('BOMPresent=' + $validBom)
$utf8strict = New-Object System.Text.UTF8Encoding($true, $true)
try { $null = $utf8strict.GetString($b); Write-Output 'SeemsValidUTF8=YES (means still UTF-8!)' } catch { Write-Output 'SeemsValidUTF8=NO (good, it is GBK)' }
$gbk = [System.Text.Encoding]::GetEncoding(936)
$txt = $gbk.GetString($b)
$hasRep = $txt.Contains([char]0xFFFD)
Write-Output ('GBKDecodeHasReplacement=' + $hasRep)
if ($txt.IndexOf('chcp') -ge 0) { Write-Output 'ContainsChcp=YES (bad!)' } else { Write-Output 'ContainsChcp=NO (good)' }
$hasCRLF = $false
for ($i=0; $i -lt $b.Length-1; $i++) { if ($b[$i] -eq 13 -and $b[$i+1] -eq 10) { $hasCRLF = $true; break } }
Write-Output ('HasCRLF=' + $hasCRLF)
$lines = $txt -split "`r`n"
Write-Output ('LineCount=' + $lines.Count)
Write-Output ('Line2=' + $lines[2])
Write-Output ('Line39=' + $lines[39])
Write-Output ('Line22=' + $lines[22])