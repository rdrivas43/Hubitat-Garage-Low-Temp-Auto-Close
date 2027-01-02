# Garage Low-Temp Auto-Close for Hubitat

A Hubitat Elevation app that closes any garage door left open for a set number of minutes while the garage is colder than a threshold you choose.

**Current version:** 2.1.0 (2027-01-01)

> **Safety:** this app closes doors unattended and relies on the opener's own safety sensors to detect obstructions. Turn on the override switch while working in the garage.

## Features

- Separate countdown for each door
- Warning (notification, light or siren) before a door closes; 10 seconds on new installs
- Close commands sent one door at a time, a few seconds apart
- Checks that doors closed, retries once, then notifies you if a door is still open
- Override switch to turn auto-close off
- Alert when the temperature sensor goes silent, and auto-close pauses rather than act on an old reading (after 6 hours, adjustable)
- Reminders while a door that failed to close is still open in the cold
- Optional motion sensors: doors wait until nobody has moved for a few minutes

## Install

**With Hubitat Package Manager:** choose **Install > From a URL** and paste:
`https://raw.githubusercontent.com/rdrivas43/Hubitat-Garage-Low-Temp-Auto-Close/main/packageManifest.json`

**By hand:**

1. In Hubitat, open **Apps Code**, add a new app, choose **Import** and paste:
   `https://raw.githubusercontent.com/rdrivas43/Hubitat-Garage-Low-Temp-Auto-Close/main/Garage_Low_Temp_Auto_Close.groovy`
2. Save, then go to **Apps > Add User App > Garage Low-Temp Auto-Close**.

## Update

Paste the new code over the existing entry in **Apps Code** and save (don't add it as a new app). Then open the installed app and click **Done**.

## Version history

- **2.1.0** (2027-01-01): Pauses when the temperature sensor is silent; reminders after a failed close; optional motion sensors; new installs warn for 10 seconds and start with debug logging off; points out a missing warning or notification device; Hubitat Package Manager support. Existing installs keep their saved warning time
- **2.0.1** (2026-12-27): Namespace changed from `43C` to `rdrcode`; added `importUrl`. No change to how doors are monitored or closed
- **2.0.0** (2026-12-21): Separate countdown per door, warning before closing, one retry then leave alone, silent sensor alert, hub restart handling, hourly check, 1 degree buffer
- **1.0.0**: Original version
