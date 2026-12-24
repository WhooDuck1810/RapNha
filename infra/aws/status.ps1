# Xem server đang bật hay tắt; nếu đang bật thì xem cả các container và RAM.
. "$PSScriptRoot\common.ps1"

$instance = Get-StackOutput InstanceId
$state = Get-InstanceState $instance
Write-Host "Server $instance`: $state"
if ($state -eq 'running') {
	Write-Host "Bật từ: $(Invoke-Aws ec2 describe-instances --instance-ids $instance --query 'Reservations[0].Instances[0].LaunchTime') (giờ UTC)"
	Invoke-Server $instance 'rapnha status'
	Write-Host (Get-StackOutput Url)
}
