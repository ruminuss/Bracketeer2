# Bracketeer3 stage 1: summarizes the CSV written by -Dbracketeer3.timing=<csv>.
# CSV line: nanoTime,event,docId,value   (events T0, T1, T2, T3, U)
# Per document: latency = T3 - (last T0 before that T3), U in ms, number of T1 events.
# Usage: pwsh Summarize-Timing.ps1 -Csv <file> [-Skip 5]
param(
    [Parameter(Mandatory = $true)][string]$Csv,
    [int]$Skip = 5
)

function Get-Percentile([double[]]$sorted, [double]$p) {
    if ($sorted.Count -eq 0) { return [double]::NaN }
    $rank = [math]::Ceiling($p * $sorted.Count)
    $sorted[[math]::Max(1, $rank) - 1]
}

$rows = Get-Content $Csv | Where-Object { $_.Trim() } | ForEach-Object {
    $c = $_.Split(',')
    [pscustomobject]@{ T = [long]$c[0]; Ev = $c[1]; Doc = $c[2]; Val = [long]$c[3] }
}

$result = foreach ($g in ($rows | Group-Object Doc)) {
    $ev = $g.Group | Sort-Object T
    $lastT0 = $null
    $lat = [System.Collections.Generic.List[double]]::new()
    $u = [System.Collections.Generic.List[double]]::new()
    $t1 = 0
    foreach ($e in $ev) {
        switch ($e.Ev) {
            'T0' { $lastT0 = $e.T }
            'T1' { $t1++ }
            'T3' {
                if ($null -ne $lastT0) {
                    $lat.Add(($e.T - $lastT0) / 1e6)
                    $lastT0 = $null   # each T0 pairs with at most one T3
                }
            }
            'U' { $u.Add($e.Val / 1e6) }
        }
    }
    $latS = @($lat | Select-Object -Skip $Skip | Sort-Object)
    $uS = @($u | Select-Object -Skip $Skip | Sort-Object)
    [pscustomobject][ordered]@{
        Doc           = $g.Name
        T1Total       = $t1
        LatencyN      = $latS.Count
        LatMedian_ms  = [math]::Round((Get-Percentile $latS 0.5), 1)
        LatP95_ms     = [math]::Round((Get-Percentile $latS 0.95), 1)
        UN            = $uS.Count
        UMedian_ms    = [math]::Round((Get-Percentile $uS 0.5), 2)
        UP95_ms       = [math]::Round((Get-Percentile $uS 0.95), 2)
    }
}
$result | Format-Table -AutoSize
