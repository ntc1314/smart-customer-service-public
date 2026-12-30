Add-Type -AssemblyName System.Drawing
foreach ($f in @('Snipaste_2026-08-30_22-11-58.png','Snipaste_2026-08-30_22-07-58.png','Snipaste_2026-08-30_22-06-56.png')) {
  $src = [System.Drawing.Image]::FromFile("C:\Users\Administrator\Pictures\$f")
  $w = [int]($src.Width * 0.5)
  $h = [int]($src.Height * 0.5)
  $bmp = New-Object System.Drawing.Bitmap($w, $h)
  $g = [System.Drawing.Graphics]::FromImage($bmp)
  $g.InterpolationMode = 'HighQualityBicubic'
  $g.DrawImage($src, 0, 0, $w, $h)
  $out = "C:\Users\Administrator\Pictures\small_$f"
  $bmp.Save($out, [System.Drawing.Imaging.ImageFormat]::Jpeg)
  $g.Dispose()
  $bmp.Dispose()
  $src.Dispose()
  Write-Output $out
}
