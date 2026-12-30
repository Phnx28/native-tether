package app.tether.client.shizuku;

interface IShellExecutor {
    void destroy() = 16777114;
    String exec(in String[] cmd) = 1;
}
