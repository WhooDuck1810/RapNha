# Phần dùng chung của các script trong thư mục này.
$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [Text.Encoding]::UTF8

$StackName = 'rapnha'
$ParametersFile = Join-Path $PSScriptRoot 'parameters.local.json'

if (-not (Get-Command aws -ErrorAction SilentlyContinue)) {
	throw 'Chưa có AWS CLI. Cài từ https://aws.amazon.com/cli/ rồi chạy lại.'
}
if (-not (Test-Path $ParametersFile)) {
	throw "Chưa có $ParametersFile. Chép parameters.example.json thành tên đó rồi điền giá trị của bạn."
}
$Settings = Get-Content $ParametersFile -Raw -Encoding UTF8 | ConvertFrom-Json
$Region = $Settings.Region

# Chạy AWS CLI, dừng script nếu lệnh lỗi.
function Invoke-Aws {
	$output = & aws @args --region $Region --output text
	if ($LASTEXITCODE -ne 0) {
		throw "Lệnh aws $($args[0]) $($args[1]) bị lỗi, xem dòng phía trên."
	}
	return $output
}

function Get-StackOutput([string] $Name) {
	return Invoke-Aws cloudformation describe-stacks --stack-name $StackName --query "Stacks[0].Outputs[?OutputKey=='$Name'].OutputValue"
}

function Get-InstanceState([string] $InstanceId) {
	return Invoke-Aws ec2 describe-instances --instance-ids $InstanceId --query 'Reservations[0].Instances[0].State.Name'
}

# Chạy một lệnh trên server qua SSM, không cần SSH. Đừng đưa mật khẩu vào đây: AWS lưu lại lịch sử lệnh.
function Invoke-Server([string] $InstanceId, [string] $Command) {
	$id = Invoke-Aws ssm send-command --instance-ids $InstanceId --document-name AWS-RunShellScript --parameters "commands=$Command" --query Command.CommandId
	do {
		Start-Sleep -Seconds 3
		$status = Invoke-Aws ssm list-command-invocations --command-id $id --query 'CommandInvocations[0].Status'
	} while ($status -in 'Pending', 'InProgress', 'Delayed', 'None')
	Invoke-Aws ssm get-command-invocation --command-id $id --instance-id $InstanceId --query '[StandardOutputContent,StandardErrorContent]' | Out-Host
	if ($status -ne 'Success') {
		throw "Lệnh trên server kết thúc với trạng thái $status."
	}
}

# Chờ tới khi trang web trả lời qua HTTPS, giống như người xem sẽ mở.
function Wait-Site([string] $Url, [int] $Minutes) {
	$deadline = (Get-Date).AddMinutes($Minutes)
	while ((Get-Date) -lt $deadline) {
		try {
			$response = Invoke-WebRequest "$($Url)api/health" -UseBasicParsing -TimeoutSec 10
			if ($response.StatusCode -eq 200) {
				return
			}
		}
		catch {
			$code = [int] $_.Exception.Response.StatusCode
			if ($code -eq 404) {
				Write-Warning 'Trang trả về 404. Proxy chưa có phần của RapNha, hoặc IP của bạn đã đổi: chạy allow-ips.ps1.'
			}
		}
		Write-Host '.' -NoNewline
		Start-Sleep -Seconds 5
	}
	throw "Chờ $Minutes phút mà $Url chưa trả lời. Xem status.ps1."
}
