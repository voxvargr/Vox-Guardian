$ErrorActionPreference = 'Stop'
$action = New-ScheduledTaskAction -Execute 'F:\Vox Guardian\build_bg.bat'
$trigger = New-ScheduledTaskTrigger -Once -At (Get-Date).AddSeconds(5)
$settings = New-ScheduledTaskSettingsSet -StartWhenAvailable -DontStopOnIdleEnd -ExecutionTimeLimit (New-TimeSpan -Hours 3)
$null = Register-ScheduledTask -TaskName 'VoxGuardianBuild' -Action $action -Trigger $trigger -Settings $settings -Force
[Console]::WriteLine('TASK_REGISTERED')
