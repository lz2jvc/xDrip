# xDrip 2 (Enhanced Community Fork of xDrip+)

**[⬇️ Download Latest Release (APK)](https://github.com/lz2jvc/xDrip/releases)**

**xDrip 2** is an enhanced, community-driven fork of [NightscoutFoundation/xDrip](https://github.com/NightscoutFoundation/xDrip), built primarily for **MDI (pen) users** and modern Android devices, while staying synced with upstream sensor updates.

### Key Enhancements in xDrip 2
* **Bi-Exponential Insulin & Carb Modeling:** Physiological IOB/COB curves by default (with a direct settings toggle back to the legacy upstream linear model), full **42-hour basal profile** support (e.g., Tresiba), and real `U/hr` insulin activity scaling.
* **Smart Food Scanner & "Notebook":** Combine multiple foods into a single meal with an interactive **glycemic absorption & peak mini-chart**, **Barcode Scanner** (Open Food Facts), optional **Google Gemini AI photo estimation** (requires user's own API key), live `-10 g / +10 g` portion controls, and conservative **FPU (Fat-Protein Units)** tracking.
* **Sensor & Meter Improvements:** Direct **FreeStyle Libre 3 / 3 Plus** support with safe finger-stick calibration, faster **Dexcom G7 / ONE+** Bluetooth reconnect, and direct Bluetooth glucose meter support (e.g., Contour Plus / Contour Next).
* **Modern Android & UI Fixes:** Dynamic widget graph scaling for high-DPI screens, lock-screen alert privacy controls, and midnight-aligned step tracking.

> *Disclaimer: Like upstream xDrip+, xDrip 2 is an open-source tracking and visualization tool. It does not calculate or recommend insulin doses; always verify readings with a blood glucose meter and consult your healthcare provider for therapy decisions.*

<table>
   <tr>
 <td><img width="240"  alt="Screenshot_2026-12-04-20-36-09-995_com eveningoutpost dexdrip variant" src="https://github.com/user-attachments/assets/1339a2eb-091a-4b0c-b9a7-76b65499db41" /> </td>
 <td><img width="240" alt="Screenshot_2026-12-04-20-35-57-062_com eveningoutpost dexdrip variant" src="https://github.com/user-attachments/assets/30995774-db13-46c1-9d39-1b84eb8335da" /> </td>
 <td><img width="240"  alt="Screenshot_2026-12-17-09-30-30-046_com eveningoutpost dexdrip variant" src="https://github.com/user-attachments/assets/3bbeccc8-0817-4835-a100-c4347b1f4c21" /> </td>
 <td><img width="240" alt="Screenshot_2026-12-17-10-24-54-589_com eveningoutpost dexdrip variant" src="https://github.com/user-attachments/assets/9bb81641-e168-4ff5-a3d9-d35d3ef7ad24" /> </td>
 <td><img width="240" alt="Screenshot_2026-12-10-23-57-24-875_com eveningoutpost dexdrip variant" src="https://github.com/user-attachments/assets/c51ba604-ec33-40bf-9e15-00a107a8cee6" /> </td>

</table>
---

**[🌐 Official Website & Bulgarian Guide](https://lz2jvc.github.io/xDrip/)**

![Download xDrip 2 QR Code](https://api.qrserver.com/v1/create-qr-code/?size=180x180&data=https://lz2jvc.github.io/xDrip/)

## Features
* Voice, Keypad or Watch input of Treatments (Insulin/Carbs/Notes)
* Visualization of Insulin and Carb action curves + Undo/Redo
* Improved alerts and predictive low forecasting feature
* Instant data synchronization between phones and tablets
* Support for many different data sources
* Published by the Nightscout Foundation

## What does it do?

xDrip is an unofficial and independent Android app which works as data hub and processor between many different devices.

It supports wireless connections to G6, G7, Medtrum A6, Libre via NFC and Bluetooth, 630G, 640G, 670G pumps, CareSens Air and Eversense CGM via companion apps. Bluetooth Glucose Meters such as the Contour Next One, AccuChek Guide, Verio Flex & Diamond Mini as well as devices like the Pendiq 2.0 Insulin Pen.

Heart-rate and step counter data is processed from Android Wear, Garmin, Fitbit and Pebble smart-watches and watch-faces for those that show glucose values and graphs.

On some Android Wear watches, it is possible for the G6 to talk directly to the watch so it can display values even when out of range of the phone.

The app contains sophisticated charting, customization and data entry features as well as a predictive simulation model.

Instant two-way synchronization is possible by linking follower handsets, data can also be uploaded and downloaded to a Nightscout web service or uploaded directly to Tidepool, MongoDB or InfluxDB.

Customization allows for different options to configure alarms, vocalize readings, change the display preferences etc. International users can update translations from within the app too.

Your data is yours and can be exported in many different ways. xDrip also intercommunicates with other apps, for example sending and receiving live data with AndroidAPS.


## Ethos
* Developed using Rapid Prototyping methodology
* Immediate results favoured to prove concepts
* Designed to support my personal research goals
* User Choice always a high priority
* No registration or Internet access required
* Community testing and collaboration appreciated!

## Roadmap
* Calibration improvements
* Supporting the large family of devices
* Increasing automation and data backup and sync options
* More Nightscout and APS integration

## Collaboration

We welcome contributions, bug fixes, and new ideas from developers!
- Please open an **Issue** or start a **Discussion** first if you want to propose major changes.
- **Important for Pull Requests:** All PRs **must target the `test-snooze` branch** for real-device testing before being merged into `master` for release.

## Thanks
None of this would be possible without all the hard work of the xDrip and Nightscout communities who have developed such excellent software and allowed us to build upon it.

