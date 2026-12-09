$ErrorActionPreference = "Stop"
Add-Type -AssemblyName System.Drawing

$root = Join-Path $PSScriptRoot "..\app\res"
$sizes = @{ "mipmap-mdpi" = 48; "mipmap-hdpi" = 72; "mipmap-xhdpi" = 96; "mipmap-xxhdpi" = 144; "mipmap-xxxhdpi" = 192 }

function RoundedRect([System.Drawing.RectangleF]$r, [float]$radius) {
    $p = New-Object System.Drawing.Drawing2D.GraphicsPath
    $d = $radius * 2
    $p.AddArc($r.X, $r.Y, $d, $d, 180, 90)
    $p.AddArc($r.Right - $d, $r.Y, $d, $d, 270, 90)
    $p.AddArc($r.Right - $d, $r.Bottom - $d, $d, $d, 0, 90)
    $p.AddArc($r.X, $r.Bottom - $d, $d, $d, 90, 90)
    $p.CloseFigure()
    return $p
}

foreach ($k in $sizes.Keys) {
    $size = $sizes[$k]
    $dir = Join-Path $root $k
    New-Item -ItemType Directory -Force -Path $dir | Out-Null

    $s = 4
    $n = $size * $s
    $bmp = New-Object System.Drawing.Bitmap($n, $n)
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
    $g.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
    $g.Clear([System.Drawing.Color]::Transparent)

    $rect = New-Object System.Drawing.RectangleF(0, 0, $n, $n)
    $path = RoundedRect $rect ($n * 0.22)
    $brush = New-Object System.Drawing.Drawing2D.LinearGradientBrush(
        $rect,
        [System.Drawing.Color]::FromArgb(255, 58, 140, 232),
        [System.Drawing.Color]::FromArgb(255, 20, 58, 110),
        45.0)
    $g.FillPath($brush, $path)

    $pen = New-Object System.Drawing.Pen([System.Drawing.Color]::FromArgb(90, 150, 205, 255), ($n * 0.012))
    $g.DrawPath($pen, $path)

    $white = New-Object System.Drawing.SolidBrush([System.Drawing.Color]::White)
    $body = New-Object System.Drawing.RectangleF(($n * 0.24), ($n * 0.36), ($n * 0.40), ($n * 0.28))
    $bodyPath = RoundedRect $body ($n * 0.055)
    $g.FillPath($white, $bodyPath)

    $tri = New-Object System.Drawing.Drawing2D.GraphicsPath
    $pts = @(
        (New-Object System.Drawing.PointF(($n * 0.66), ($n * 0.44))),
        (New-Object System.Drawing.PointF(($n * 0.80), ($n * 0.33))),
        (New-Object System.Drawing.PointF(($n * 0.80), ($n * 0.67))),
        (New-Object System.Drawing.PointF(($n * 0.66), ($n * 0.56)))
    )
    $tri.AddPolygon($pts)
    $g.FillPath($white, $tri)

    $lens = New-Object System.Drawing.SolidBrush([System.Drawing.Color]::FromArgb(255, 30, 96, 176))
    $g.FillEllipse($lens, ($n * 0.37), ($n * 0.42), ($n * 0.14), ($n * 0.14))

    $dot = New-Object System.Drawing.SolidBrush([System.Drawing.Color]::FromArgb(255, 47, 208, 122))
    $g.FillEllipse($dot, ($n * 0.74), ($n * 0.20), ($n * 0.15), ($n * 0.15))
    $dotPen = New-Object System.Drawing.Pen([System.Drawing.Color]::FromArgb(255, 9, 30, 20), ($n * 0.018))
    $g.DrawEllipse($dotPen, ($n * 0.74), ($n * 0.20), ($n * 0.15), ($n * 0.15))

    $g.Dispose()

    $small = New-Object System.Drawing.Bitmap($size, $size)
    $g2 = [System.Drawing.Graphics]::FromImage($small)
    $g2.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
    $g2.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::HighQuality
    $g2.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
    $g2.DrawImage($bmp, 0, 0, $size, $size)
    $g2.Dispose()

    $out = Join-Path $dir "ic_launcher.png"
    $small.Save($out, [System.Drawing.Imaging.ImageFormat]::Png)
    $small.Dispose()
    $bmp.Dispose()
    Write-Output "$k -> $size px"
}
