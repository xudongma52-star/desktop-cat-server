# PowerShell 7 on the local Codex host. Input is a UTF-8 JSON array of verified public materials.
param([Parameter(Mandatory)][string]$InputFile, [long]$TaskId, [switch]$OnlyNew, [switch]$Preview)
$ErrorActionPreference = 'Stop'
$group = '教学成果奖申报书'
. (Join-Path $PSScriptRoot 'teaching-mcp.ps1')
function Assert-WebUrl([string]$Value) {
    $uri = [uri]$Value
    if (!$uri.IsAbsoluteUri -or $uri.Scheme -notin 'http','https' -or $uri.UserInfo) { throw 'Expected a public HTTP(S) source URL.' }
}
$gate = [Threading.Mutex]::new($false,'Local\DesktopCatTeachingResearch')
try {
    try { $locked = $gate.WaitOne(0) } catch [Threading.AbandonedMutexException] { $locked = $true }
    if (!$locked) { throw 'Another local teaching research update is in progress.' }
    foreach ($item in (Get-Content -LiteralPath $InputFile -Encoding utf8 -Raw | ConvertFrom-Json)) {
        foreach ($field in 'title','publisher','category','source','summary') {
            if ([string]::IsNullOrWhiteSpace($item.$field) -or $item.$field -match '[\r\n]') { throw "Invalid $field" }
        }
        if ($item.category -notin '申报书全文','指南与模板','立项公示','结项材料','改革案例','教改文章') { throw 'Unknown material category' }
        Assert-WebUrl $item.source
        if ($item.attachment) { Assert-WebUrl $item.attachment }
        # A single notice can announce several projects. Publisher and official material title identify each entry.
        $identity = "$($item.publisher.Trim())|$($item.title.Trim())"
        $digest = [Convert]::ToHexString([Security.Cryptography.SHA256]::HashData([Text.Encoding]::UTF8.GetBytes($identity)))
        $marker = "资料编号：TR-$digest"
        $existing = Invoke-Mcp 'list_knowledge_documents' @{query=$marker;limit=2}
        if ($existing.total -gt 1) { throw "Duplicate entries for $identity" }
        $title = "【$($item.category)】$($item.title)"
        $fields = [ordered]@{发布单位=$item.publisher;主题=$item.tags;摘要=$item.summary;原文=$item.source;附件=$item.attachment;发布日期=$item.publishedOn;项目级别=$item.level;项目状态=$item.status;负责人=$item.lead;申报截止=$item.deadline;研究方案=$item.plan;预期成果=$item.expected;实际成效=$item.outcome}
        # Keep verified feed dates in the catalog's 161-character excerpt, including on later edits.
        if ($item.officialFeed -eq $true) {
            $fields.Insert(0, '同步栏目', '计算机教改官方动态')
            $fields['修订日期'] = $item.revisedOn
        }
        if ($item.sections) {
            foreach ($section in $item.sections) {
                if (!$section.heading -or !$section.body) { throw 'Reading section needs a heading and body.' }
                if ($section.target -and $section.target -notin '原文','附件') { throw 'Unknown citation target.' }
                if ($section.target -eq '附件' -and !$item.attachment) { throw 'Missing citation attachment.' }
                if (($null -ne $section.page) -eq (![string]::IsNullOrWhiteSpace($section.text))) { throw 'Supply either a PDF page or an exact text fragment.' }
                if ($null -ne $section.page -and ($section.page -isnot [long] -and $section.page -isnot [int] -or $section.page -lt 1)) { throw 'Expected a positive PDF page number.' }
            }
            $fields['导读段落'] = ConvertTo-Json -InputObject @($item.sections) -Depth 5 -Compress
        }
        $current = $null
        if ($existing.total -eq 1) {
            $current = Invoke-Mcp 'get_document' @{id=$existing.documents[0].recordId}
            if ($current.recordType -ne $group -or $null -ne $current.nextOffset) { throw 'Existing entry needs review' }
            # The receipt is written with the article. A restarted worker can recover a saved item
            # even when the previous process stopped before reporting its count to the website.
            if (!$Preview -and $TaskId -and "更新任务：$TaskId" -cin ($current.content -split '\r?\n')) {
                "Verified #$($current.id) v$($current.version) $title"; continue
            }
            if ($OnlyNew -and !$Preview) { "Unchanged #$($current.id) $title"; continue }
        }
        $lines = if ($current) { @($current.content -split '\r?\n' | Where-Object {$_ -and $_ -ne $marker}) } else { @() }
        foreach ($label in $fields.Keys) {
            if ($fields[$label]) {
                if ($fields[$label] -match '[\r\n]') { throw "Multiline field $label" }
                $lines = @($lines | Where-Object {!$_.StartsWith($label+'：')})
                $lines += $label+'：'+$fields[$label]
            }
        }
        # Canonical ordering makes repeated submissions idempotent; keep any unrecognised notes.
        $order = @($fields.Keys)
        if ($lines -contains '同步栏目：计算机教改官方动态') {
            $front = @('同步栏目','发布日期','修订日期','申报截止','发布单位','主题')
            $order = $front + @($order | Where-Object { $_ -notin $front })
        }
        $orderedLines = foreach ($label in $order) { $lines | Where-Object {$_.StartsWith($label+'：')} }
        $other = $lines | Where-Object { ($_ -split '：',2)[0] -notin $order }
        $content = (@($orderedLines) + @($other | Where-Object {$_}) + $marker) -join "`n"
        if (!$Preview -and $current -and $current.content -ceq $content -and $current.title -ceq $title -and $current.visibility -eq 'PUBLIC') { "Unchanged #$($current.id) $title"; continue }
        if ($TaskId) {
            # Keep the school, year and topic at the front of the shortened catalog excerpt.
            $articleLines = @($content -split '\r?\n' | Where-Object {$_ -ne $marker -and !$_.StartsWith('更新任务：')})
            $content = ($articleLines + @("更新任务：$TaskId",$marker)) -join "`n"
        }
        # Interactive searches stage new articles privately. The website publishes this same record by ID.
        if ($Preview -and $current) {
            $savedAlready = $current.visibility -eq 'PUBLIC' -and ($OnlyNew -or $current.content -ceq $content)
            [pscustomobject]@{id=$current.id;version=$current.version;title=$item.title;summary=$item.summary;source=$item.source;saved=$savedAlready;articleTitle=$title;
                replacement=if (!$savedAlready -and $current.content -cne $content) { $content.Substring(0,$content.Length-$marker.Length) } else { '' }}
            continue
        }
        # This curated group contains public sources and is readable in the site's guest session.
        $payload = @{title=$title;content=$content;visibility='PUBLIC'}
        if ($Preview) { $payload.visibility='PRIVATE' }
        if ($current) {
            $payload.id=$current.id; $payload.version=$current.version
            $saved = Invoke-Mcp 'update_knowledge_document' $payload
        } else {
            $payload.recordType=$group; $payload.ragEnabled=$true; $payload.recallEnabled=$false
            $saved = Invoke-Mcp 'create_knowledge_document' $payload
        }
        $check = Invoke-Mcp 'get_document' @{id=$saved.id}
        if ($check.recordType -ne $group -or $check.visibility -ne $payload.visibility -or $check.content -cne $content -or $check.version -ne $saved.version) { throw 'MCP read-back did not match' }
        if ($Preview) {
            [pscustomobject]@{id=$saved.id;version=$saved.version;title=$item.title;summary=$item.summary;source=$item.source;saved=$false;articleTitle=$title;replacement=''}
            continue
        }
        "Verified #$($saved.id) v$($saved.version) $title"
    }
} finally {
    if ($locked) { $gate.ReleaseMutex() }
    $gate.Dispose()
}

