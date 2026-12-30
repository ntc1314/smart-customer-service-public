$in = $args[0]
$out = $args[1]
$utf8nb = New-Object System.Text.UTF8Encoding($false)
$gbk = [System.Text.Encoding]::GetEncoding(936)
$txt = [System.IO.File]::ReadAllText($in, $utf8nb)
$txt = $txt -replace "`r`n", "`n"
$txt = $txt -replace "`n", "`r`n"
[System.IO.File]::WriteAllText($out, $txt, $gbk)
Write-Output "converted-gbk-nobom-crlf"