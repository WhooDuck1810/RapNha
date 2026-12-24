# Tắt server. Dữ liệu trên đĩa còn nguyên.
. "$PSScriptRoot\common.ps1"

$instance = Get-StackOutput InstanceId
Invoke-Aws ec2 stop-instances --instance-ids $instance | Out-Null
Write-Host 'Đang tắt...'
Invoke-Aws ec2 wait instance-stopped --instance-ids $instance
Write-Host 'Server đã tắt, từ giờ chỉ còn tính tiền ổ đĩa.'
