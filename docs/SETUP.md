# Setup (Bazzite + NVIDIA Shield)

> The development environment this project was built in: a Bazzite (Fedora Atomic) host with the tools in a distrobox. Any machine with JDK 25, the Android SDK command-line tools, and `adb` will do; see the [README](../README.md#build-and-install) for the short version.

The host runs **Bazzite**, an immutable Fedora Atomic system. `dnf install` on the host is blocked, and layering packages with `rpm-ostree` is discouraged. All development tools therefore live in a **Fedora 44 distrobox called `android`**. The box shares the home folder and network with the host, so the project folder, the Android SDK, and the Wi-Fi connection to the Shield all work normally. Only system packages (Java) stay inside the box.

## 1. Create and enter the dev box (on the Bazzite host)

```bash
distrobox create --name android --image registry.fedoraproject.org/fedora-toolbox:44
distrobox enter android
```

Everything below runs **inside the box**.

## 2. Install Claude Code

```bash
curl -fsSL https://claude.ai/install.sh | bash
claude --version
```

The first run of `claude` opens a browser to log in (needs a paid Claude plan).

## 3. Prepare the Shield

1. Settings → Device Preferences → About → highlight **Build** and press OK 7 times.
2. Device Preferences → Developer options → turn on **Network debugging**. Note the IP address it shows.
3. The first time a computer connects, accept the "Allow debugging?" prompt on the TV and tick "Always allow from this computer".

## 4. Get the project and let Claude Code do the rest

```bash
cd ~/Documents
git clone https://github.com/lankyjames/underscore.git
cd underscore
claude
```

Paste the **Setup** prompt from PROMPTS.md. Claude Code installs Java, the Android SDK command-line tools, and adb, writes the environment file, and connects to the Shield.

## What it ends up with (for reference / manual fallback)

- **Java:** `sudo dnf install -y java-25-openjdk-devel` (Java 21 isn't packaged for Fedora 44).
- **Android SDK:** command-line tools unzipped to `~/Android/Sdk/cmdline-tools/latest` (download link from developer.android.com/studio → "Command line tools only"), then:
  ```bash
  yes | sdkmanager --licenses
  sdkmanager "platform-tools"
  ```
  Gradle downloads the SDK platform and build tools the project needs automatically.
- **Environment file** `~/.bashrc.d/android.sh` (Fedora's `.bashrc` loads this folder automatically):
  ```bash
  if command -v javac >/dev/null 2>&1; then
    export JAVA_HOME=$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")
  fi
  export ANDROID_HOME=$HOME/Android/Sdk
  export PATH=$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH
  ```
  The `JAVA_HOME` line only applies when Java exists, so plain Bazzite terminals (no Java) don't complain.
- **Shield connection:** `adb connect <SHIELD_IP>:5555`, then `adb devices` should list it as `device`.

## Every time you come back

```bash
distrobox enter android
cd ~/Documents/underscore   # wherever you cloned it
claude
```

Always start Claude Code from inside the box; that's where Java lives.

## Gotchas we've hit

- `dnf install` on the Bazzite host → "Fedora Atomic images utilize rpm-ostree instead". Use the distrobox.
- `java-21-openjdk-devel` → "No match" on Fedora 44. Use `java-25-openjdk-devel`.
- `JAVA_HOME is set to an invalid directory` → Java wasn't installed in the box yet, or the env file pointed at a hard-coded path. The env file above avoids this.
