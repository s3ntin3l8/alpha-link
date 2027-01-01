# Design system

Alpha Remote uses one field console system on the web remote and the Android app. The screen is dark so live view stays the brightest thing in the frame, and exposure numbers stay readable in sun and at night.

## Color

| Role | Value | Use |
| --- | --- | --- |
| Ink | `#10110F` | Page background |
| Panel | `#181714` | Cards, fields, control surfaces |
| Raised | `#24221E` | Hover and secondary fills |
| Line | `#3A3832` | Borders and dividers |
| Cream | `#F3EFE6` | Primary text |
| Muted | `#E4DDD0` | Secondary text |
| Subtle | `#C9C2B4` | Hints and inactive labels |
| Amber | `#D7A15A` | Primary action, shutter, selected state |
| Amber ink | `#1A140C` | Text on amber |
| Focus | `#B7E0C4` | Connected, focused, ready |
| Record | `#C4473A` | Movie recording |
| Danger | `#F0A090` | Errors |

Amber is the only strong accent. Green marks a live connection or focus. Red is reserved for recording and errors.

## Type

- IBM Plex Sans for interface text. It stays clear at small sizes and does not compete with the live view.
- IBM Plex Mono for shutter, aperture, ISO, compensation, and other camera values.

Labels are small, uppercase, and widely tracked. Body text is regular weight. Headings are medium weight.

## Shape and controls

- Corners are 12px on panels and fields.
- The shutter is a circle. Movie recording uses the record red.
- Ordered camera values use sliders. Named modes use chips or selects.
- Spacing follows an 8px rhythm: 8, 16, 24, 40.

## Motion and feedback

Controls answer on touch-down. A press scales the control slightly and returns when the finger lifts. The shutter is the stronger moment: it compresses, the phone ticks, and a new still briefly lights the live-view edge. Reduced motion keeps the color change and drops the scale and the flash. On Android, haptics follow the system setting. The web remote vibrates only where the browser allows it. A slider ticks only when the value steps.

## Where it lives

- Web tokens: `src/app/globals.css`
- Android tokens: `android/app/src/main/java/dev/alpharemote/app/ui/theme/Theme.kt`
- Fonts are bundled in the Android app so they still load when the phone is on the camera Wi-Fi and has no internet.
