package com.voxguardian.app;

// Narrow, parameter-free read operations. No shell command or path can be supplied.
interface IGuardianPrivilegedService {
    int uid() = 1;
    String neighbors() = 2;
    // Reserved lifecycle transaction required by the official Shizuku API.
    void destroy() = 16777114;
}
