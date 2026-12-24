# Copy to dev-env.local.psd1 (ignored by Git) and enter the paths of your machine.
# The variables CUN_JAVA_HOME, CUN_FNM_EXE, CUN_FNM_DIR and CUN_MAVEN_CACHE override these values.
@{
    # Required. Folder of a JDK 21; it contains bin\java.exe and bin\javac.exe.
    JavaHome   = 'C:\path\to\jdk-21'

    # Optional when fnm is on PATH.
    FnmExe     = 'C:\path\to\fnm\fnm.exe'

    # Optional. Where fnm keeps Node.js versions; remove the line to use fnm's default.
    FnmDir     = 'C:\path\to\fnm\data'

    # Optional, without spaces. Remove the line to use Maven's default (.m2 in the user folder).
    MavenCache = 'C:\path\to\maven-cache'
}
