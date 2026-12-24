# Đưa một phiên bản mới lên server đang bật. Không kèm tham số thì lấy commit mới nhất trên nhánh chính.
# Bản mới không chạy được thì server tự quay lại bản cũ.
param([string] $Version)
. "$PSScriptRoot\common.ps1"

if (-not $Version) {
	$Version = (& git ls-remote origin refs/heads/main).Split("`t")[0]
}
if ($Version -notmatch '^[0-9a-f]{40}$') {
	throw 'Phiên bản phải là mã commit đầy đủ, 40 ký tự.'
}
$instance = Get-StackOutput InstanceId
if ((Get-InstanceState $instance) -ne 'running') {
	throw 'Server đang tắt, chạy start.ps1 trước.'
}
Invoke-Server $instance "rapnha deploy $Version"
Write-Host "Đang chạy phiên bản $Version."
