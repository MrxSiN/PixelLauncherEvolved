# At a Glance plugins

Any Android app that can send a broadcast can put a card in At a Glance. The person sees the steps for
Tasker, MacroDroid and Home Assistant, with their key filled in, under **At a Glance > Plugins**.

## Sending

- Action: `my.github.MrxSiN.pixellauncherevolved.action.GLANCE`
- Package: the launcher's, `com.google.android.apps.nexuslauncher`
- Values: extras of any simple type, or a data address `glance://<category>?title=...&key=...` for tools with
  few extra fields. An extra wins over the same name in the address. Use one or both.

```
adb shell am broadcast -p com.google.android.apps.nexuslauncher \
  -a my.github.MrxSiN.pixellauncherevolved.action.GLANCE \
  --es key YOUR_KEY --es category delivery --es title Shoes --es text "Out for delivery" --ei progress 66
```

| Name | Meaning | Limit |
| --- | --- | --- |
| `key` | the person's key; not needed from an app they allowed | |
| `category` | which card and design, see below; anything else is `automation` | |
| `id` | tells several cards of one category apart; the newest is shown | 40 characters |
| `title` | required | 80 characters |
| `text` | second line | 160 characters |
| `progress` | 0 to 100 | |
| `values` | numbers joined by commas, drawn as a line | last 60 |
| `items` | `Name=Reading;Name=Reading`; a reading in % fills its pill | 4, 24 characters each |
| `minutes` | how long it stays; 240 when left out | 1 to 10080 |
| `open` | what a tap opens: a package, or an `https`, `http` or `geo` address | 500 characters |
| `clear` | `true` removes the card with this category and id | |

| `category` | Card | Design |
| --- | --- | --- |
| `home` | Smart home | cookie, readings as filled pills |
| `fitness` | Steps | wavy ring that closes into a cookie at the goal |
| `travel` | Trips | aeroplane along an arc |
| `delivery` | Deliveries | parcel rolling along a road |
| `tasks` | To-do | wavy ring |
| `devices` | Devices | batteries as pills; `items` in % join the phone's own |
| `finance` | Rates | `values` as a line |
| `automation` | Automation | wavy bar |

A card shows only while its category's card is switched on, and comes before that card's own content.

## Who is believed

A broadcast is taken only with the right key, or from an app the person allowed. The second needs the app to
share its identity (`BroadcastOptions.setShareIdentityEnabled(true)`); it is then listed under Plugins to allow.
Anything else is dropped. A new key ends the old one. The key, the cards and the allowed apps are in no
backup or preset. Everything received is untrusted text: cut to the limits above, stripped of control and
direction characters, and never run or used to start anything but the kinds of `open` above.
