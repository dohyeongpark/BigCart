param([string]$Layout, [string]$Out)
# Draws a layout JSON (texts and lines) to a JPEG. No non-ASCII text in this file on purpose (PowerShell 5.1 encoding).
Add-Type -AssemblyName System.Drawing
$j = Get-Content -Path $Layout -Encoding UTF8 -Raw | ConvertFrom-Json
$bmp = New-Object System.Drawing.Bitmap([int]$j.width, [int]$j.height)
$g = [System.Drawing.Graphics]::FromImage($bmp)
$g.TextRenderingHint = [System.Drawing.Text.TextRenderingHint]::AntiAlias
$g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
$bg = [System.Drawing.Color]::FromArgb(255, [int]$j.bg[0], [int]$j.bg[1], [int]$j.bg[2])
$g.Clear($bg)
$ink = New-Object System.Drawing.SolidBrush([System.Drawing.Color]::FromArgb(255, 34, 34, 38))
$pen = New-Object System.Drawing.Pen([System.Drawing.Color]::FromArgb(255, 60, 60, 64), 3)
$pen.DashStyle = [System.Drawing.Drawing2D.DashStyle]::Dash
$fmt = [System.Drawing.StringFormat]::GenericTypographic
foreach ($t in $j.texts) {
    $style = [System.Drawing.FontStyle]::Regular
    if ($t.bold) { $style = [System.Drawing.FontStyle]::Bold }
    $font = New-Object System.Drawing.Font($j.font, [single]$t.size, $style, [System.Drawing.GraphicsUnit]::Pixel)
    $sz = $g.MeasureString([string]$t.text, $font, 4000, $fmt)
    $x = [single]$t.x
    if ($t.align -eq "r") { $x = [single]$t.x - $sz.Width }
    if ($t.align -eq "c") { $x = [single]$t.x - $sz.Width / 2 }
    $g.DrawString([string]$t.text, $font, $ink, $x, [single]$t.y, $fmt)
    $font.Dispose()
}
foreach ($l in $j.lines) { $g.DrawLine($pen, [single]$l[0], [single]$l[1], [single]$l[2], [single]$l[3]) }
$codec = [System.Drawing.Imaging.ImageCodecInfo]::GetImageEncoders() | Where-Object { $_.MimeType -eq "image/jpeg" }
$ep = New-Object System.Drawing.Imaging.EncoderParameters(1)
$ep.Param[0] = New-Object System.Drawing.Imaging.EncoderParameter([System.Drawing.Imaging.Encoder]::Quality, [long]93)
$bmp.Save($Out, $codec, $ep)
$g.Dispose(); $bmp.Dispose()
Write-Output ("saved " + $Out)
