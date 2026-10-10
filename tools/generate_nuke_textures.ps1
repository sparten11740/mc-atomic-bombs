Add-Type -AssemblyName System.Drawing

$output = Join-Path $PSScriptRoot "..\src\main\resources\assets\ultrasplosive\textures\block"
New-Item -ItemType Directory -Force -Path $output | Out-Null

$textures = @{
    "nuke_body.png" = @("#D0AD32", "#B88D24")
    "nuke_shadow.png" = @("#706F2D", "#555522")
    "nuke_metal.png" = @("#3E4548", "#272D30")
    "nuke_label.png" = @("#202020", "#101010")
        "nuke_display.png" = @("#171D21", "#101417")
        "nuke_led.png" = @("#FF4D33", "#E42A22")
}

foreach ($entry in $textures.GetEnumerator()) {
    $bitmap = New-Object System.Drawing.Bitmap 16, 16
    $primary = [System.Drawing.ColorTranslator]::FromHtml($entry.Value[0])
    $secondary = [System.Drawing.ColorTranslator]::FromHtml($entry.Value[1])
    for ($y = 0; $y -lt 16; $y++) {
        for ($x = 0; $x -lt 16; $x++) {
            $color = if ((($x + ($y * 3)) % 11) -eq 0) { $secondary } else { $primary }
            $bitmap.SetPixel($x, $y, $color)
        }
    }
    $path = Join-Path $output $entry.Key
    $bitmap.Save($path, [System.Drawing.Imaging.ImageFormat]::Png)
    $bitmap.Dispose()
}
