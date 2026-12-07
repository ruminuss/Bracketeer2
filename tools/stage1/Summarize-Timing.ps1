# Bracketeer3 stage 1: summarizes the CSV written by -Dbracketeer3.timing=<csv>.
# CSV line: nanoTime,event,docId,value   (events T0, T1, T2, T3, U)
#
# Per document, T0 events are split into groups (gap between consecutive T0 > -GapMs, default 500).
#   Burst  = group with >= -BurstMin T0s (default 20); single edit = smaller group.
#   Latency of a group = first T3 after the group's LAST T0 whose run (the last run completed before that T3)
#            started after that T0 and before the next group's first T0, minus the last T0.
#   Groups without such a T3 (redraw skipped or run still stale) are counted as "NoT3", not paired with anything.
#   For a burst, T1Run = number of T1 from the group's first T0 up to the next group's first T0 (or the end).
# Latency and U are reported separately for single edits and bursts, skipping the first -Skip samples.
# Run_ms = T2 - T1 of each processing run (the run's own work), median and mean, first -Skip runs skipped.
# Usage: pwsh Summarize-Timing.ps1 -Csv <file> [-Skip 5] [-GapMs 500] [-BurstMin 20]
param(
    [Parameter(Mandatory = $true)][string]$Csv,
    [int]$Skip = 5,
    [int]$GapMs = 500,
    [int]$BurstMin = 20
)

function Get-Percentile([double[]]$sorted, [double]$p) {
    if ($sorted.Count -eq 0) { return [double]::NaN }
    $rank = [math]::Ceiling($p * $sorted.Count)
    $sorted[[math]::Max(1, $rank) - 1]
}

function Get-Round($v, $d) { if ([double]::IsNaN($v)) { $v } else { [math]::Round($v, $d) } }

$rows = Get-Content $Csv | Where-Object { $_.Trim() } | ForEach-Object {
    $c = $_.Split(',')
    [pscustomobject]@{ T = [long]$c[0]; Ev = $c[1]; Doc = $c[2]; Val = [long]$c[3] }
}

$gapNs = [long]$GapMs * 1000000
$latRows = @()
$burstRows = @()
$totals = @()

foreach ($g in ($rows | Group-Object Doc)) {
    $ev = @($g.Group | Sort-Object T)

    # runs: T1 start, T3 -> start of the last run completed (T2) before it
    $t1s = [System.Collections.Generic.List[long]]::new()
    $t3 = [System.Collections.Generic.List[object]]::new()   # @{T=; RunStart=}
    $t0s = [System.Collections.Generic.List[long]]::new()
    $us = [System.Collections.Generic.List[double]]::new()
    $runs = [System.Collections.Generic.List[double]]::new()
    $lastT1 = $null; $doneT1 = $null
    foreach ($e in $ev) {
        switch ($e.Ev) {
            'T0' { $t0s.Add($e.T) }
            'T1' { $t1s.Add($e.T); $lastT1 = $e.T }
            'T2' { $doneT1 = $lastT1; if ($null -ne $lastT1) { $runs.Add(($e.T - $lastT1) / 1e6) } }
            'T3' { $t3.Add([pscustomobject]@{ T = $e.T; RunStart = $doneT1 }) }
            'U' { $us.Add($e.Val / 1e6) }
        }
    }

    # group the T0s
    $groups = [System.Collections.Generic.List[object]]::new()
    foreach ($t in $t0s) {
        $cur = if ($groups.Count) { $groups[$groups.Count - 1] } else { $null }
        if ($cur -and ($t - $cur.Last) -le $gapNs) { $cur.Last = $t; $cur.Size++ }
        else { $groups.Add([pscustomobject]@{ First = $t; Last = $t; Size = 1 }) }
    }

    $single = [System.Collections.Generic.List[double]]::new()
    $burst = [System.Collections.Generic.List[double]]::new()
    $noT3Single = 0; $noT3Burst = 0
    for ($i = 0; $i -lt $groups.Count; $i++) {
        $grp = $groups[$i]
        $end = if ($i + 1 -lt $groups.Count) { $groups[$i + 1].First } else { [long]::MaxValue }
        $hit = $t3 | Where-Object { $_.T -gt $grp.Last -and $null -ne $_.RunStart -and $_.RunStart -gt $grp.Last -and $_.RunStart -lt $end } | Select-Object -First 1
        $isBurst = $grp.Size -ge $BurstMin
        if ($hit) {
            $ms = ($hit.T - $grp.Last) / 1e6
            if ($isBurst) { $burst.Add($ms) } else { $single.Add($ms) }
        } elseif ($isBurst) { $noT3Burst++ } else { $noT3Single++ }
        if ($isBurst) {
            $n = @($t1s | Where-Object { $_ -ge $grp.First -and $_ -lt $end }).Count
            $burstRows += [pscustomobject][ordered]@{
                Doc = $g.Name; BurstT0 = $grp.Size
                SpanSec = [math]::Round(($grp.Last - $grp.First) / 1e9, 1); T1Run = $n
                Lat_ms = if ($hit) { [math]::Round(($hit.T - $grp.Last) / 1e6, 1) } else { 'noT3' }
            }
        }
    }

    $ls = @($single | Select-Object -Skip $Skip | Sort-Object)
    $us2 = @($us | Select-Object -Skip $Skip | Sort-Object)
    $rs = @($runs | Select-Object -Skip $Skip | Sort-Object)
    $rMean = if ($rs.Count) { ($rs | Measure-Object -Average).Average } else { [double]::NaN }
    $latRows += [pscustomobject][ordered]@{
        Doc = $g.Name; Groups = $groups.Count; Single = $single.Count + $noT3Single; NoT3 = $noT3Single; LatN = $ls.Count
        LatMedian_ms = Get-Round (Get-Percentile $ls 0.5) 1; LatP95_ms = Get-Round (Get-Percentile $ls 0.95) 1
        UN = $us2.Count; UMedian_ms = Get-Round (Get-Percentile $us2 0.5) 2; UP95_ms = Get-Round (Get-Percentile $us2 0.95) 2
        RunN = $rs.Count; RunMedian_ms = Get-Round (Get-Percentile $rs 0.5) 1; RunMean_ms = Get-Round $rMean 1
    }
    $totals += [pscustomobject][ordered]@{ Doc = $g.Name; T1Total = $t1s.Count; BurstsNoT3 = $noT3Burst }
}

'Single edits (groups of < {0} T0), first {1} skipped:' -f $BurstMin, $Skip
$latRows | Format-Table -Property * -AutoSize | Out-String -Width 200
'Bursts (groups of >= {0} T0): T1Run is the number of processing runs during the burst:' -f $BurstMin
if ($burstRows.Count) { $burstRows | Format-Table -AutoSize | Out-String -Width 200 } else { '(none)' }
'Totals:'
$totals | Format-Table -AutoSize | Out-String -Width 200
