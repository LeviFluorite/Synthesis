# 推送 GitHub 的兜底脚本：本机 github.com 的默认 DNS 经常解析到连不上的 IP
# （2026-11-29 实测：默认 20.27.177.113 超时，140.82.116.3 / 20.200.245.247 可用），
# 而 git 自带的重试不会换 IP，于是表现为 `Connection was reset` / `Failed to connect`。
#
# 用法（在仓库任意目录）：
#   powershell -File tools/git_push.ps1            # push origin 当前分支
#   powershell -File tools/git_push.ps1 -Branch main
#
# 先试直连，再按 IP 列表逐个用 --resolve 方式重试；成功即停。
param(
    [string]$Remote = "origin",
    [string]$Branch = "",
    [int]$TimeoutSeconds = 180
)

$ErrorActionPreference = "Continue"
$env:GIT_TERMINAL_PROMPT = "0"

$repo = (git rev-parse --show-toplevel 2>$null)
if (-not $repo) { Write-Host "不在 git 仓库里"; exit 1 }
Set-Location $repo

if (-not $Branch) {
    $Branch = (git rev-parse --abbrev-ref HEAD).Trim()
}
Write-Host "仓库: $repo  分支: $Branch  远端: $Remote"

# 实测可用的 GitHub 边缘 IP（会变，失败时把新测到的加进这个列表）
$ips = @(
    "140.82.116.3",
    "20.200.245.247",
    "140.82.114.3",
    "140.82.121.3",
    "4.237.22.38",
    "140.82.113.3",
    "20.233.83.145"
)

function Invoke-Push([string[]]$gitArgs) {
    $out = & git @gitArgs 2>&1 | Out-String
    return @{ Code = $LASTEXITCODE; Out = $out }
}

# ① 直连
Write-Host "--- 直连 ---"
$r = Invoke-Push @("push", $Remote, $Branch)
if ($r.Code -eq 0) {
    Write-Host "push ok（直连）"
    Write-Host ($r.Out.Trim())
    exit 0
}
Write-Host "直连失败: $((($r.Out.Trim() -split "`n") | Select-Object -Last 1))"

# ② 逐个 IP 重试
foreach ($ip in $ips) {
    Write-Host "--- 通过 $ip 重试 ---"
    $r = Invoke-Push @(
        "-c", "http.curloptResolve=github.com:443:$ip",
        "-c", "http.version=HTTP/1.1",
        "-c", "http.postBuffer=524288000",
        "push", $Remote, $Branch
    )
    if ($r.Code -eq 0) {
        Write-Host "push ok（$ip）"
        Write-Host ($r.Out.Trim())
        exit 0
    }
    Write-Host "失败: $((($r.Out.Trim() -split "`n") | Select-Object -Last 1))"
}

Write-Host "全部失败：网络到 github.com 不通。"
Write-Host "可选：开代理（系统设置里已配 127.0.0.1:7890，目前没开），或稍后重试。"
exit 1
