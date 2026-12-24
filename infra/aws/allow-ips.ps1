# Đổi danh sách IP được vào. Không kèm tham số thì chỉ xem IP hiện tại của bạn.
#   .\allow-ips.ps1 203.0.113.10 203.0.113.20
param(
	[string] $Ip1,
	[string] $Ip2
)
. "$PSScriptRoot\common.ps1"

$mine = (Invoke-RestMethod https://checkip.amazonaws.com).Trim()
if (-not $Ip1) {
	Write-Host "IP hiện tại của bạn: $mine"
	Write-Host "Đang cho phép: $($Settings.Parameters.AllowedIp1) $($Settings.Parameters.AllowedIp2)"
	return
}

function ConvertTo-Cidr([string] $Ip) {
	if (-not $Ip) {
		return ''
	}
	$address = $null
	$plain = $Ip -replace '/32$', ''
	if ($plain -notmatch '^\d{1,3}(\.\d{1,3}){3}$' -or -not [Net.IPAddress]::TryParse($plain, [ref] $address)) {
		throw "$Ip không phải địa chỉ IPv4."
	}
	return "$plain/32"
}

$Settings.Parameters.AllowedIp1 = ConvertTo-Cidr $Ip1
$Settings.Parameters.AllowedIp2 = ConvertTo-Cidr $Ip2
if ($mine -notin ($Ip1 -replace '/32$', ''), ($Ip2 -replace '/32$', '')) {
	Write-Warning "IP hiện tại của bạn là $mine, không nằm trong danh sách mới."
}

& aws cloudformation deploy --stack-name $StackName --region $Region --template-file "$PSScriptRoot\rapnha.yaml" `
	--capabilities CAPABILITY_IAM --no-fail-on-empty-changeset --tags app=rapnha `
	--parameter-overrides "AllowedIp1=$($Settings.Parameters.AllowedIp1)" "AllowedIp2=$($Settings.Parameters.AllowedIp2)"
if ($LASTEXITCODE -ne 0) {
	throw 'CloudFormation bị lỗi, danh sách cũ vẫn được dùng.'
}
$json = $Settings | ConvertTo-Json -Depth 5
[IO.File]::WriteAllText($ParametersFile, $json, (New-Object Text.UTF8Encoding $false))

$instance = Get-StackOutput InstanceId
if ((Get-InstanceState $instance) -eq 'running') {
	Invoke-Server $instance 'rapnha allow-ips'
}
Write-Host "Xong. Nhớ sửa cả dòng import trên proxy: $(Get-StackOutput ProxyLine) $($Settings.Parameters.AllowedIp1) $($Settings.Parameters.AllowedIp2)"
