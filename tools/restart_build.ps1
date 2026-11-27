$sched = Get-ScheduledTask -TaskName 'VoxGuardianBuild' -ErrorAction SilentlyContinue
if ($sched) { Unregister-ScheduledTask -TaskName 'VoxGuardianBuild' -Confirm:$false }
$action = New-ScheduledTaskAction -Execute 'F:\Vox Guardian\build_bg.bat'
$trigger = New-ScheduledTaskTrigger -Once -At (Get-Date).AddSeconds(3)
$settings = New-ScheduledTaskSettingsSet -StartWhenAvailable -ExecutionTimeLimit (New-TimeSpan -Hours 3)
$null = Register-ScheduledTask -TaskName 'VoxGuardianBuild' -Action $action -Trigger $trigger -Settings $settings -Force
[Console]::WriteLine('BUILD_RESTARTED_VIA_TASK_SCHEDULER')
