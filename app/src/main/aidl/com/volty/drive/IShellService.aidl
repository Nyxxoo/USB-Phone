// Binder interface for the Shizuku user service.
// The service runs in a separate process started by Shizuku with the shell uid,
// so the app can run privileged shell commands through it.
package com.volty.drive;

interface IShellService {
    String exec(String cmd);
    int uid();
}
