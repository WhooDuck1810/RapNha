# Bật server, chờ trang trả lời rồi in link.
. "$PSScriptRoot\common.ps1"

$instance = Get-StackOutput InstanceId
$url = Get-StackOutput Url
$state = Get-InstanceState $instance
if ($state -eq 'stopping') {
	Write-Host 'Server đang tắt dở, chờ tắt xong rồi bật lại...'
	Invoke-Aws ec2 wait instance-stopped --instance-ids $instance
}
Invoke-Aws ec2 start-instances --instance-ids $instance | Out-Null
Write-Host 'Đang bật server, thường mất khoảng hai phút' -NoNewline
Wait-Site $url 10
Write-Host "`nRạp đã mở: $url"
Write-Host 'Server tự tắt sau 30 phút không có ai trong phòng, hoặc sau 12 giờ. Muốn tắt ngay: stop.ps1'
