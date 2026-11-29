Add-Type -AssemblyName System.Drawing
$brandDirectory = Join-Path $PSScriptRoot '..\docs\branding'
[System.IO.Directory]::CreateDirectory($brandDirectory) | Out-Null
function New-BookPath {
    $path = [System.Drawing.Drawing2D.GraphicsPath]::new([System.Drawing.Drawing2D.FillMode]::Alternate)
    $path.AddLine(36,30,72,30)
    $path.AddBezier(72,30,76,30,78,32,78,36)
    $path.AddLine(78,36,78,72)
    $path.AddBezier(78,72,78,76,76,78,72,78)
    $path.AddLine(72,78,36,78)
    $path.AddBezier(36,78,32,78,30,76,30,72)
    $path.AddLine(30,72,30,36)
    $path.AddBezier(30,36,30,32,32,30,36,30)
    $path.CloseFigure()
    $path.StartFigure()
    $path.AddLine(40,34,71,34)
    $path.AddBezier(71,34,73,34,74,35,74,37)
    $path.AddLine(74,37,74,71)
    $path.AddBezier(74,71,74,73,73,74,71,74)
    $path.AddLine(71,74,40,74)
    $path.CloseFigure()
    return ,$path
}
$bitmap = [System.Drawing.Bitmap]::new(512,512)
$graphics = [System.Drawing.Graphics]::FromImage($bitmap)
$graphics.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
$graphics.Clear([System.Drawing.ColorTranslator]::FromHtml('#202A32'))
$graphics.ScaleTransform([single](512.0/108),[single](512.0/108))
$gold = [System.Drawing.SolidBrush]::new([System.Drawing.ColorTranslator]::FromHtml('#E6CBA6'))
$spine = [System.Drawing.SolidBrush]::new([System.Drawing.ColorTranslator]::FromHtml('#B58D59'))
$cream = [System.Drawing.SolidBrush]::new([System.Drawing.ColorTranslator]::FromHtml('#FFF4DF'))
$book = New-BookPath
$graphics.FillPath($gold,$book)
$graphics.FillRectangle($spine,35,34,2,40)
$triangle = [System.Drawing.PointF[]]@([System.Drawing.PointF]::new(48,44),[System.Drawing.PointF]::new(64,54),[System.Drawing.PointF]::new(48,64))
$graphics.FillPolygon($cream,$triangle)
$graphics.Dispose()
$bitmap.Save((Join-Path $brandDirectory 'play-store-icon-512.png'),[System.Drawing.Imaging.ImageFormat]::Png)
$preview = [System.Drawing.Bitmap]::new(816,300)
$layout = [System.Drawing.Graphics]::FromImage($preview)
$layout.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
$layout.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
$layout.Clear([System.Drawing.ColorTranslator]::FromHtml('#F5F2EB'))
foreach ($slot in 0..2) {
    $left = 24 + 264 * $slot
    $clip = [System.Drawing.Drawing2D.GraphicsPath]::new()
    if ($slot -eq 1) { $clip.AddEllipse($left,20,240,240) }
    else { $clip.AddRectangle([System.Drawing.Rectangle]::new($left,20,240,240)) }
    $state = $layout.Save()
    $layout.SetClip($clip)
    if ($slot -lt 2) { $layout.DrawImage($bitmap,$left,20,240,240) }
    else {
        $layout.FillRectangle([System.Drawing.Brushes]::LightSteelBlue,$left,20,240,240)
        $layout.TranslateTransform($left,20)
        $layout.ScaleTransform([single](240.0/108),[single](240.0/108))
        $layout.FillPath([System.Drawing.Brushes]::MidnightBlue,$book)
        $layout.FillPolygon([System.Drawing.Brushes]::MidnightBlue,$triangle)
    }
    $layout.Restore($state)
    $clip.Dispose()
}
$layout.Dispose()
$preview.Save((Join-Path $brandDirectory 'launcher-preview.png'),[System.Drawing.Imaging.ImageFormat]::Png)
$preview.Dispose(); $bitmap.Dispose(); $gold.Dispose(); $spine.Dispose(); $cream.Dispose(); $book.Dispose()
Write-Output 'Rendered Play Store icon and launcher preview under docs/branding.'
