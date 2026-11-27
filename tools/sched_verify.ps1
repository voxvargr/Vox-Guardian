$ErrorActionPreference = 'Continue'
$task = Get-ScheduledTask -TaskName 'VoxGuardianBuild' -ErrorAction SilentlyContinue
if ($task) { Unregister-ScheduledTask -TaskName 'VoxGuardianBuild' -Confirm:$false }
$action = New-ScheduledTaskAction -Execute 'F:\Vox Guardian\verify_bg.bat'
$trigger = New-ScheduledTaskTrigger -Once -At (Get-Date).AddSeconds(3)
$settings = New-ScheduledTaskSettingsSet -StartWhenAvailable -ExecutionTimeLimit (New-TimeSpan -Hours 2)
$null = Register-ScheduledTask -TaskName 'VoxGuardianBuild' -Action $action -Trigger $trigger -Settings $settings -Force
[Console]::WriteLine('VERIFY_TASK_SCHEDULED')
