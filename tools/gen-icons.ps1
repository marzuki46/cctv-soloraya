$ErrorActionPreference = "Stop"
$dir = Join-Path $PSScriptRoot "..\app\res\drawable"
New-Item -ItemType Directory -Force -Path $dir | Out-Null

function V([string]$name, [string]$path) {
    $xml = @"
<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp"
    android:height="24dp"
    android:viewportWidth="24"
    android:viewportHeight="24">
    <path
        android:fillColor="#FFFFFFFF"
        android:pathData="$path" />
</vector>
"@
    [System.IO.File]::WriteAllText((Join-Path $dir $name), $xml.Trim() + "`n", (New-Object System.Text.UTF8Encoding($false)))
}

V "ic_search.xml" "M15.5,14h-0.79l-0.28,-0.27C15.41,12.59 16,11.11 16,9.5 16,5.91 13.09,3 9.5,3S3,5.91 3,9.5 5.91,16 9.5,16c1.61,0 3.09,-0.59 4.23,-1.57l0.27,0.28v0.79l5,4.99L20.49,19l-4.99,-5zM9.5,14C7.01,14 5,11.99 5,9.5S7.01,5 9.5,5 14,7.01 14,9.5 11.99,14 9.5,14z"
V "ic_refresh.xml" "M17.65,6.35C16.2,4.9 14.21,4 12,4c-4.42,0 -7.99,3.58 -7.99,8s3.57,8 7.99,8c3.73,0 6.84,-2.55 7.73,-6h-2.08c-0.82,2.33 -3.04,4 -5.65,4 -3.31,0 -6,-2.69 -6,-6s2.69,-6 6,-6c1.66,0 3.14,0.69 4.22,1.78L13,11h7V4l-2.35,2.35z"
V "ic_ping.xml" "M20.38,8.57l-1.23,1.85a8,8 0,0 1,-0.22,7.58H5.07A8,8 0,0 1,15.58,6.85l1.85,-1.23A10,10 0,0 0,3.35,19a2,2 0,0 0,1.72,1h13.85a2,2 0,0 0,1.74,-1 10,10 0,0 0,-0.27,-10.44zM10.59,15.41a2,2 0,0 0,2.83,0l5.66,-8.49 -8.49,5.66a2,2 0,0 0,0,2.83z"
V "ic_star.xml" "M22,9.24l-7.19,-0.62L12,2 9.19,8.63 2,9.24l5.46,4.73L5.82,21 12,17.27 18.18,21l-1.63,-7.03L22,9.24zM12,15.4l-3.76,2.27 1,-4.28 -3.32,-2.88 4.38,-0.38L12,6.1l1.71,4.04 4.38,0.38 -3.32,2.88 1,4.28L12,15.4z"
V "ic_star_on.xml" "M12,17.27L18.18,21l-1.64,-7.03L22,9.24l-7.19,-0.61L12,2 9.19,8.63 2,9.24l5.46,4.73L5.82,21z"
V "ic_back.xml" "M20,11H7.83l5.59,-5.59L12,4l-8,8 8,8 1.41,-1.41L7.83,13H20v-2z"
V "ic_open.xml" "M19,19H5V5h7V3H5a2,2 0,0 0,-2,2v14a2,2 0,0 0,2,2h14c1.1,0 2,-0.9 2,-2v-7h-2v7zM14,3v2h3.59l-9.83,9.83 1.41,1.41L19,6.41V10h2V3h-7z"
V "ic_chevron.xml" "M10,6L8.59,7.41 13.17,12l-4.58,4.59L10,18l6,-6z"
V "ic_camera.xml" "M17,10.5V7c0,-0.55 -0.45,-1 -1,-1H4c-0.55,0 -1,0.45 -1,1v10c0,0.55 0.45,1 1,1h12c0.55,0 1,-0.45 1,-1v-3.5l4,4v-11l-4,4z"
V "ic_close.xml" "M19,6.41L17.59,5 12,10.59 6.41,5 5,6.41 10.59,12 5,17.59 6.41,19 12,13.41 17.59,19 19,17.59 13.41,12z"
V "ic_play.xml" "M8,5v14l11,-7z"

Write-Output "OK ikon"
