# DSCE Navigator

An Android app that helps new students find their way around the Dayananda Sagar College of Engineering (DSCE) campus in Bengaluru.

Mobile Application Development Lab mini project, 5th semester CSE.

## The problem

The campus is big. New students cannot easily find their department or the admission desks. Google Maps and OpenStreetMap do not show our campus buildings or the walkways inside the campus.

## The solution

DSCE Navigator has its own campus map with numbered buildings and its own walking paths. A student searches for a department or building, and the app draws the walking route from their current location, with the distance and walking time.

## Features

- Search by department, building name or building number
- Live location with a route that follows the campus walkways
- 2D map (osmdroid) and 3D map (MapLibre with 3D buildings)
- Side panel listing every building and what is inside it
- Joint buildings handled (for example AIML is reached via CSE, or through its back gate when you are nearer to it)
- Departments list, Admission guide (which desk, where, contact), Report a wrong location, About
- Light and dark theme

## SDG alignment

- SDG 4, Quality Education (target 4.a): a campus that is easier to find and use
- SDG 11, Sustainable Cities and Communities (target 11.7): a clear, safe way around a shared campus space

## Built with

- Java and Android Studio
- osmdroid (2D map, free, no API key)
- MapLibre GL JS and OpenFreeMap in a WebView (3D map)
- Our own walkway graph and shortest-path (Dijkstra) routing
- Android LocationManager, rotation-vector compass, Material components

## How to run

1. Open the project in Android Studio and let Gradle sync.
2. Run it on a phone or emulator with internet access.
3. Allow the location permission when asked.

## Project structure

Java files in `app/src/main/java/com/example/dscenavigator/`:

| File | What it does |
|---|---|
| `SplashActivity` | Opening screen with the logo |
| `HomeActivity` | Home screen with the feature cards and theme toggle |
| `MainActivity` | 2D map (osmdroid) with search, route and building panel |
| `Campus3DActivity` | 3D map screen (loads `campus3d.html` in a WebView) |
| `DepartmentsActivity` | List of all departments |
| `AdmissionActivity` | Admission guide screen |
| `ReportActivity` | Report a wrong location |
| `AboutActivity` | About, team and SDG alignment |
| `CampusData` | Places, walkway graph and route rules |
| `CampusGraph` | Shortest-path (Dijkstra) routing |
| `CampusBuildings` | Numbered buildings and their departments |
| `Place` | A named location with latitude and longitude |
| `PlaceAdapter` | Shows places in a list |
| `AdmissionInfo` | Admission desks and contact details |

Other important files:

| File or folder | What it is |
|---|---|
| `app/src/main/assets/campus3d.html` | The 3D map page (MapLibre) |
| `app/src/main/res/layout/` | All screen layouts and list-item layouts |
| `app/src/main/res/drawable/` | Backgrounds, icons and the app logo |
| `app/src/main/res/values/` and `values-night/` | Colours and themes for light and dark mode |
| `app/src/main/AndroidManifest.xml` | Screens, permissions (internet, location) |
| `app/release/app-release.apk` | The installable app |
| `docs/index.html` | Download page |
| `gradle/libs.versions.toml` | Library versions |

## Team

| Name | USN |
|---|---|
| Gokulkrishana Reddy | 1DS25CS405 |
| Mohan B Patil | 1DS25CS409 |
| Ningappa S Padatari | 1DS25CS411 |
| Sanketh RM | 1DS25CS418 |

## Credits

Map data © OpenStreetMap contributors. 2D map tiles by the Humanitarian OpenStreetMap Team. 3D map style by OpenFreeMap.
