# A7R III Remote

A local remote for a Sony A7R III. It covers the part of Imaging Edge Mobile that matters at the camera: join the body over Wi-Fi, watch live view, change exposure, focus, and fire the shutter.

This project is not affiliated with Sony. Imaging Edge, Alpha, and A7R III are trademarks of Sony.

The web remote and the Android app share one field design system: dark surfaces, amber actions, IBM Plex Sans for the interface, and IBM Plex Mono for exposure values. The tokens are listed in `DESIGN.md`.

## What works

The A7R III does not use Sony's current Camera Remote SDK. That SDK starts at later bodies such as the A7R IV. This app uses the camera's built-in Wi-Fi remote service instead, the JSON command API that Imaging Edge Mobile and other third-party remotes have used with this generation.

On a computer that has joined the camera network, the app can:

- Find the camera and start remote shooting mode
- Show a large live view, with a compact histogram, grid, and highlight warning over the picture
- Half-press to focus, then take a still
- Start and stop movie recording
- Change ISO, shutter, aperture, exposure compensation, and focus on the shooting screen. White balance, color temperature, drive, self-timer, flash, image quality, and picture transfer stay in Settings, and a control stays hidden when the camera does not list it
- Tap the live view to set a focus point when the camera lists touch AF
- Zoom in and out on the live view when the body lists `actZoom` and a power-zoom lens is reporting its position
- Hold the shutter for bulb, or for a burst when the drive mode is continuous
- Hold the shutter to lock interval shooting. The lock waits 3, 5, or 10 seconds before the first shot, then keeps taking photos until Unlock
- Save the postview JPEG from each single remote still, and open the last shot from the thumbnail for full-screen review
- Run an interval timer that repeats the remote shutter while Ctrl w/ Smartphone stays open
- Save the listed camera settings as a named preset on the compact shooting strip, apply that set with one tap, overwrite it, or delete it
- Copy pictures from the card when the camera is in Send to Smartphone

A simulator is included so the screen can be tried without the camera. It is labeled and does not fire a real shutter. A second simulator opens the card listing. Presets can be saved and applied on the simulator.

Presets keep the settings the connected camera currently lists and that this app can set, including exposure, focus, white balance, drive, movie format, and the other listed setters. A setting the camera does not list, or that is read-only, is left out. Applying a preset sets each saved value the camera still accepts. If a value is rejected or no longer listed, the rest still apply and the screen shows what did not apply. Presets stay on this device.

## What this does not replace yet

The A7R III does not offer card listing or download on the remote shooting API used by Ctrl w/ Smartphone. `getContentList`, `setCameraFunction`, and the later Camera Remote SDK are not available on this body. Transfer uses the camera's Send to Smartphone service instead, the same UPnP listing Imaging Edge Mobile uses. That path returns JPEG, including a JPEG stand-in when the card file is RAW. It does not download the ARW original. Original, 2M, and VGA choose among the JPEG copies the camera lists. They do not send a size command, because this transfer service does not offer one. Background transfer is not in this version.

The Android app can join the camera Wi-Fi from the QR code or by touching the phone to the N mark. After a successful join, the app remembers that camera Wi-Fi and can reconnect. The computer remote remembers the last camera address. Location tagging is in the Android app, because the camera receives that over Bluetooth. The interval timer is an app-side repeat of the remote shutter. It is not a camera interval mode, and it stops if the remote session ends.

USB tethering with PC Remote is a separate path, used by tools such as gphoto2. This first version stays on the Wi-Fi remote the camera already uses with a phone.

Some controls from older Sony bodies are often missing on this generation, including card transfer through the shooting API, silent shooting, and sometimes touch AF. Power zoom appears only when the camera lists `actZoom` and the mounted lens reports a zoom box. A prime or a lens without power zoom leaves those buttons hidden. Movie file format appears only when the camera lists `setMovieFileFormat` and the formats it currently allows. A body that only reports supported formats, without that setter, leaves the control hidden. The app asks the camera which commands are available and hides the rest. Exposure mode, ISO, shutter, aperture, white balance, and focus still have to be allowed by the physical dial.

To copy pictures already on the card:

1. Leave Ctrl w/ Smartphone. The two Wi-Fi modes cannot run together.
2. MENU → Network → Send to Smartphone Func → Send to Smartphone.
3. Choose Select on Smartphone to list the card, or select pictures on the body.
4. Join the DIRECT- Wi-Fi shown on the camera. The address is usually still `192.168.122.1`, on the transfer service at port `64321`.
5. Choose **Transfer pictures from the card**. Choose Original, 2M, or VGA, then save selected pictures or save all.

Sony documents those three Send to Smartphone sizes, and says the choice is made in the Sony phone app. The A7R III transfer service used here lists JPEG copies. It does not expose a command that sets the size. Original downloads the largest JPEG the camera lists. 2M downloads a listed copy of about 2 megapixels when the listing includes that resolution. VGA downloads a listed copy of about 640×480, or the camera's small JPEG copy when that listing has no resolution. If the camera did not list the chosen size, the save stops and says so. The app does not resize the downloaded file. RAW still arrives as JPEG. Movies ignore the size choice.

On the phone, saved files go to Pictures/Alpha Remote or Movies/Alpha Remote. On the computer, the browser downloads them. This transfer path, including which sizes a live A7R III lists, has not been checked against the camera in this build.

## Android

The phone app lives in `android/`. It is a native Kotlin app with Material 3. On the camera, open MENU, Network, Ctrl w/ Smartphone, Connection. In the app, scan the QR code on the camera, or touch the phone to the N mark. Android asks you to approve the camera Wi-Fi, then the app connects to `192.168.122.1`. After that join succeeds, Reconnect uses the saved Wi-Fi details. Forget this camera clears them. You can also join that Wi-Fi yourself and connect. The app binds camera traffic to the camera network so Android does not send the commands out over mobile data. NFC needs the camera in shooting mode, with Ctrl w/ Smartphone on. If Imaging Edge Mobile is installed, a tap may open that app instead; open Alpha Remote first, then touch the N mark.

The shooting screen keeps a large live view, Photo/Video, the shutter, and the controls used while shooting. Tap ISO, shutter, aperture, or exposure compensation to open a scale, and drag to the value the camera lists. Focus opens as a choice. Movie quality and movie file format stay in Settings while Video is selected, and each stays hidden when the camera does not list it. The scale closes from Done, the system back button, a touch outside it, a few seconds without a touch, switching Photo/Video, or pressing the shutter. The presets button beside Settings opens save and recall. Touch the live view to focus. Zoom appears only when a power-zoom lens reports its position. Otherwise the live view shows the focal length when the frame includes it. Portrait puts those controls under the live view. Landscape puts the live view on the left and the controls on the right. An unfolded foldable or other wide screen splits live view and controls, without stretching the phone layout. Color temperature appears only when the camera lists Color Temperature and a Kelvin range.

Location linkage is separate from the Wi-Fi remote. On the camera, turn Bluetooth Function on, leave Bluetooth Rmt Ctrl off, and turn Loc. Info. Link Set. on. For the first pairing, open Bluetooth Settings, Pairing. In the app, choose Find camera, then Pair, and allow location and nearby-device access. The app keeps sending the phone location while that link is on, including when you are shooting on the camera body. Stop location ends the Bluetooth session.

Needs JDK 17 or newer and the Android SDK (platform 35). Point `ANDROID_HOME` at the SDK, or set `sdk.dir` in `android/local.properties`.

Run the unit tests, check the screen snapshots, and build the debug APK:

```bash
bash android/scripts/test-and-apk.sh
```

The same checks run on pushes to `main`. The debug APK is written to `android/app/build/outputs/apk/debug/app-debug.apk`. That debug build is for local development. It is signed with the machine debug certificate, which changes from one build machine to another. The simulator buttons work without the camera. On the simulator, Settings can switch the live frame between landscape and portrait. Open the transfer simulator to try the card listing. Save a Photo or Video preset from the presets button and recall it from that sheet. Touch the live view to focus. Hist, Grid, and High turn those live-view overlays on. The last-shot thumbnail opens the saved picture full screen. Hold the shutter to lock interval shooting after the chosen delay.

Phone installs use the signed release APK on the GitHub release. From `v0.3.2` onward, those APKs are signed with the same certificate, SHA-256 `51:AE:10:B2:4E:4B:01:ED:AF:DC:57:F9:DF:A7:93:80:76:58:D8:B4:BE:3C:C3:B6:14:72:5B:93:D1:83:8E:95`. Releases through `v0.3.1` were each signed with a different debug certificate, so Android rejects an update over one of those installs. Uninstall Alpha Remote once, then install `v0.3.2`. Later releases update in place, including through Obtainium.

The installable APK for this release is `alpha-remote-v0.3.2.apk` on the GitHub release.

Releases are cut by Release Please. Each push to `main` opens or updates a release pull request from the Conventional Commit titles since the last tag, and writes `CHANGELOG.md` into that pull request. Merging that pull request makes Release Please tag the version and publish the GitHub release. The same workflow then builds the signed APK from that tag and attaches `alpha-remote-vX.Y.Z.apk` and its SHA-256 checksum. While the version stays below 1.0, a feature bumps the patch number.

Build the signed release APK with the release keystore. The keystore stays outside the repository, in `~/.android/alpha-remote-release/release.keystore`, with the passwords in `~/.android/alpha-remote-release/credentials.env`. GitHub Actions reads the repository signing secrets.

```bash
bash android/scripts/assemble-release.sh
```

The signed APK is written to `android/app/build/outputs/apk/release/app-release.apk`. A push to `main` also stores the same signed APK as the Actions artifact `alpha-remote-release-apk`. That artifact needs a GitHub login and expires. The release workflow is what publishes the APK Obtainium installs. If a release is missing its APK, rerun Release Please with the existing tag.

To build the debug APK without the tests:

```bash
cd android
./gradlew assembleDebug
```

A page opened on the public internet cannot reach the camera. The camera only answers on its own Wi-Fi, usually at `192.168.122.1`.

## Run it

```bash
npm install
npm run dev
```

`npm run dev` can reach the camera. A production build keeps camera connections off unless you start it with `ALLOW_CAMERA_CONNECT=1`, because the hosted copy of this page cannot join your camera Wi-Fi.

Then open the local address printed by the dev server.

To try the controls first, choose **Open the simulator**. To try picture transfer, choose **Open the transfer simulator**.

To use the A7R III:

1. Set Airplane Mode to Off.
2. MENU → Network → Ctrl w/ Smartphone → On.
3. MENU → Network → Ctrl w/ Smartphone → Connection.
4. If the screen shows a QR code, press Delete to show the SSID and password.
5. Join that `DIRECT-` Wi-Fi network from the computer running this app. The computer will lose its normal internet connection while it is joined.
6. Choose **Connect to A7R III**. Leave the address as `192.168.122.1` unless the camera shows a different one.

The camera has to stay in that remote connection screen. If a command is rejected, the dial or menu on the body is often locking that setting.

## Scripts

```bash
npm run dev
npm run build
npm test
npm run lint
```

## Notes

- A single remote still is written on the camera card. The camera also returns a postview JPEG. The web remote downloads that JPEG, and the Android app saves it to Pictures/Alpha Remote. Both remotes can open that last saved still full screen. The histogram, grid, and highlight warning are drawn from the live-view JPEG. They are not camera menu overlays. If the body lists `setPostviewImageSize`, the app asks for Original, or for 2M when Original is not listed. This generation often omits that command, and then the app saves whatever postview the camera returns. The ARW original stays on the card. To copy a card file, use Send to Smartphone and picture transfer.
- Remote shooting cannot list the card. Transfer cannot run live view or fire the shutter.
- Only local camera addresses are accepted, so the app cannot be pointed at an arbitrary website.
- Firmware 3.10 is the last A7R III system software Sony published. Remote control is built into that firmware; the old PlayMemories camera app is not required.
