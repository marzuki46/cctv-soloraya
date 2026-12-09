$ErrorActionPreference = "Stop"
$dir = Join-Path $PSScriptRoot "..\app\res\drawable"
New-Item -ItemType Directory -Force -Path $dir | Out-Null

function W([string]$name, [string]$content) {
    $path = Join-Path $dir $name
    [System.IO.File]::WriteAllText($path, $content.Trim() + "`n", (New-Object System.Text.UTF8Encoding($false)))
}

W "bg_screen.xml" @'
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android">
    <gradient
        android:angle="270"
        android:startColor="#12253F"
        android:centerColor="#0A1626"
        android:endColor="#070D18"
        android:type="linear" />
</shape>
'@

W "bg_card.xml" @'
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android">
    <corners android:radius="18dp" />
    <solid android:color="#0F1A2C" />
    <stroke android:width="1dp" android:color="#22314D" />
</shape>
'@

W "bg_card_ripple.xml" @'
<?xml version="1.0" encoding="utf-8"?>
<ripple xmlns:android="http://schemas.android.com/apk/res/android"
    android:color="#333D9BFF">
    <item android:id="@android:id/mask">
        <shape>
            <corners android:radius="18dp" />
            <solid android:color="#FFFFFFFF" />
        </shape>
    </item>
    <item>
        <shape>
            <corners android:radius="18dp" />
            <solid android:color="#0F1A2C" />
            <stroke android:width="1dp" android:color="#22314D" />
        </shape>
    </item>
</ripple>
'@

W "bg_chip.xml" @'
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android">
    <corners android:radius="100dp" />
    <solid android:color="#121E31" />
    <stroke android:width="1dp" android:color="#22314D" />
</shape>
'@

W "bg_chip_sel.xml" @'
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android">
    <corners android:radius="100dp" />
    <gradient
        android:angle="0"
        android:startColor="#2F86E6"
        android:endColor="#1D5CB0" />
    <stroke android:width="1dp" android:color="#5CA9F5" />
</shape>
'@

W "bg_search.xml" @'
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android">
    <corners android:radius="15dp" />
    <solid android:color="#0B1524" />
    <stroke android:width="1dp" android:color="#22314D" />
</shape>
'@

W "bg_btn.xml" @'
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android">
    <corners android:radius="15dp" />
    <gradient
        android:angle="0"
        android:startColor="#2F86E6"
        android:endColor="#1A57A8" />
</shape>
'@

W "bg_btn_ghost.xml" @'
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android">
    <corners android:radius="14dp" />
    <solid android:color="#16233A" />
    <stroke android:width="1dp" android:color="#2A3B5A" />
</shape>
'@

W "bg_pill.xml" @'
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android">
    <corners android:radius="7dp" />
    <solid android:color="#CC0A1426" />
    <stroke android:width="1dp" android:color="#3322314D" />
</shape>
'@

W "bg_pill_live.xml" @'
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android">
    <corners android:radius="7dp" />
    <solid android:color="#D9143A26" />
    <stroke android:width="1dp" android:color="#3D1F6B45" />
</shape>
'@

W "bg_pill_off.xml" @'
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android">
    <corners android:radius="7dp" />
    <solid android:color="#D93A1616" />
    <stroke android:width="1dp" android:color="#4D6B2A2A" />
</shape>
'@

W "bg_pill_unknown.xml" @'
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android">
    <corners android:radius="7dp" />
    <solid android:color="#D933280F" />
    <stroke android:width="1dp" android:color="#4D6B5A1E" />
</shape>
'@

W "bg_ping_good.xml" @'
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android">
    <corners android:radius="7dp" />
    <solid android:color="#E610321F" />
    <stroke android:width="1dp" android:color="#4D1E6B42" />
</shape>
'@

W "bg_ping_mid.xml" @'
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android">
    <corners android:radius="7dp" />
    <solid android:color="#E633280F" />
    <stroke android:width="1dp" android:color="#4D6B5A1E" />
</shape>
'@

W "bg_ping_bad.xml" @'
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android">
    <corners android:radius="7dp" />
    <solid android:color="#E63A1616" />
    <stroke android:width="1dp" android:color="#4D6B2A2A" />
</shape>
'@

W "bg_thumb.xml" @'
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android">
    <corners android:radius="13dp" />
    <gradient
        android:angle="270"
        android:startColor="#12203A"
        android:endColor="#0A111D" />
</shape>
'@

W "bg_overlay.xml" @'
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android">
    <gradient
        android:angle="270"
        android:startColor="#00000000"
        android:centerColor="#33000000"
        android:endColor="#B3000000" />
</shape>
'@

W "bg_empty_icon.xml" @'
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android"
    android:shape="oval">
    <solid android:color="#13233B" />
    <stroke android:width="1dp" android:color="#22314D" />
</shape>
'@

W "bg_circle_btn.xml" @'
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android"
    android:shape="oval">
    <solid android:color="#121E31" />
    <stroke android:width="1dp" android:color="#22314D" />
</shape>
'@

W "bg_live_dot.xml" @'
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android"
    android:shape="oval">
    <solid android:color="#2FD07A" />
</shape>
'@

W "bg_progress.xml" @'
<?xml version="1.0" encoding="utf-8"?>
<layer-list xmlns:android="http://schemas.android.com/apk/res/android">
    <item android:id="@android:id/background">
        <shape>
            <corners android:radius="2dp" />
            <solid android:color="#1A2740" />
        </shape>
    </item>
    <item android:id="@android:id/progress">
        <clip>
            <shape>
                <corners android:radius="2dp" />
                <solid android:color="#3D9BFF" />
            </shape>
        </clip>
    </item>
</layer-list>
'@

W "bg_topbar.xml" @'
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android">
    <solid android:color="#0B1220" />
</shape>
'@

Write-Output "OK: $((Get-ChildItem $dir -Filter *.xml).Count) drawable"
