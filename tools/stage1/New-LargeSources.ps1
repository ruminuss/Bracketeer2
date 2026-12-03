# Bracketeer3 stage 1: generates large test sources (Big.java, big.cpp), 500 functions, ~10,000 lines each.
# Usage: pwsh New-LargeSources.ps1 -OutDir <folder>
param(
    [Parameter(Mandatory = $true)][string]$OutDir,
    [int]$Methods = 500
)

New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

function New-Body([string]$indent, [int]$i) {
    # 16 lines per function body (nested if / for / while), so 500 functions give about 10,000 lines with the 4 line frame.
    $lines = @(
        "if (n > $i) {",
        "    for (int i = 0; i < n; i++) {",
        "        while (s < i + $i) {",
        "            if ((s % 2) == 0) {",
        "                s += i;",
        "            } else {",
        "                s += 1;",
        "            }",
        "        }",
        "        if (s > 1000) {",
        "            s -= (i * 2);",
        "        }",
        "    }",
        "}"
    )
    ($lines | ForEach-Object { "$indent$_" })
}

# Java
$sb = [System.Text.StringBuilder]::new()
[void]$sb.AppendLine('public class Big {')
for ($m = 0; $m -lt $Methods; $m++) {
    [void]$sb.AppendLine("    public static int method$m(int n) {")
    [void]$sb.AppendLine('        int s = 0;')
    foreach ($l in (New-Body '        ' $m)) { [void]$sb.AppendLine($l) }
    [void]$sb.AppendLine('        return s;')
    [void]$sb.AppendLine('    }')
    [void]$sb.AppendLine('')
}
[void]$sb.AppendLine('}')
$java = Join-Path $OutDir 'Big.java'
[System.IO.File]::WriteAllText($java, $sb.ToString(), [System.Text.UTF8Encoding]::new($false))

# C++
$sb = [System.Text.StringBuilder]::new()
[void]$sb.AppendLine('namespace big {')
for ($m = 0; $m -lt $Methods; $m++) {
    [void]$sb.AppendLine("int function$m(int n) {")
    [void]$sb.AppendLine('    int s = 0;')
    foreach ($l in (New-Body '    ' $m)) { [void]$sb.AppendLine($l) }
    [void]$sb.AppendLine('    return s;')
    [void]$sb.AppendLine('}')
    [void]$sb.AppendLine('')
}
[void]$sb.AppendLine('}')
$cpp = Join-Path $OutDir 'big.cpp'
[System.IO.File]::WriteAllText($cpp, $sb.ToString(), [System.Text.UTF8Encoding]::new($false))

foreach ($f in $java, $cpp) {
    '{0}: {1} lines' -f $f, @(Get-Content $f).Count
}
