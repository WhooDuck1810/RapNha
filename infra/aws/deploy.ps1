# Tạo server lần đầu, hoặc cập nhật stack sau khi sửa template hay parameters.local.json.
# Lệnh này tạo tài nguyên có tính tiền, nên luôn hỏi trước.
. "$PSScriptRoot\common.ps1"

$previousError = $ErrorActionPreference
$ErrorActionPreference = 'Continue'
$existingAmi = & aws cloudformation describe-stacks --stack-name $StackName --region $Region --output text --query "Stacks[0].Parameters[?ParameterKey=='AmiId'].ParameterValue" 2>$null
$exists = $LASTEXITCODE -eq 0
$ErrorActionPreference = $previousError

if ($exists) {
	# Đổi AMI là tạo lại server và mất dữ liệu, nên giữ nguyên AMI cũ
	$ami = $existingAmi
}
else {
	$ami = Invoke-Aws ssm get-parameter --name /aws/service/ami-amazon-linux-latest/al2023-ami-kernel-default-arm64 --query Parameter.Value
}

$account = Invoke-Aws sts get-caller-identity --query Account
Write-Host "Tài khoản AWS $account, region $Region."
Write-Host 'Sẽ tạo hoặc cập nhật: 1 server t4g.small, ổ đĩa 20 GB, security group, IAM role, 1 budget.'
Write-Host 'Server tính tiền theo giờ khi bật; ổ đĩa tính tiền cả khi server tắt.'
if ((Read-Host 'Gõ "dong y" để tiếp tục') -ne 'dong y') {
	Write-Host 'Đã dừng, chưa thay đổi gì.'
	return
}

$overrides = @("AmiId=$ami")
foreach ($property in $Settings.Parameters.PSObject.Properties) {
	$overrides += "$($property.Name)=$($property.Value)"
}
& aws cloudformation deploy --stack-name $StackName --region $Region --template-file "$PSScriptRoot\rapnha.yaml" `
	--capabilities CAPABILITY_IAM --no-fail-on-empty-changeset --tags app=rapnha --parameter-overrides $overrides
if ($LASTEXITCODE -ne 0) {
	throw 'CloudFormation bị lỗi, xem dòng phía trên.'
}
# Từ giờ CloudFormation từ chối mọi thay đổi làm server bị tạo lại
Invoke-Aws cloudformation set-stack-policy --stack-name $StackName --stack-policy-body "file://$PSScriptRoot/stack-policy.json"

Write-Host "`nXong. Việc còn lại:"
Write-Host "1. Trên proxy, thêm dòng này trước khối handle cuối cùng: $(Get-StackOutput ProxyLine) $($Settings.Parameters.AllowedIp1) $($Settings.Parameters.AllowedIp2)"
Write-Host '2. Chạy start.ps1, rồi tạo hai tài khoản theo README.'
