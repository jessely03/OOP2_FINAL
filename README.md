# NaviGo - Group Trip Planner

## 1. Project Overview

NaviGo is a Java Swing desktop application designed to make group trip planning easier and more organized.

When planning a group trip, travelers often use different applications for maps, schedules, communication, and expense management. This can make it difficult to coordinate information and keep everyone updated.

NaviGo provides a centralized platform where users can organize their trips, explore destinations, manage schedules, track shared expenses, and communicate with other group members.

The application focuses on Taiwan travel destinations and aims to provide a convenient and integrated trip-planning experience.

## 2. Main Features

### 2.1 Trip Management
- Create a new trip.
- Join an existing trip using an invitation code.
- Manage different trips within the application.
- Share trip information with other members.

### 2.2 Trip Calendar and Itinerary
- Organize daily travel schedules.
- Add activities and destinations to the itinerary.
- Assign dates and time slots to activities.
- Detect overlapping schedules.
- Add places directly from the Explore page to the calendar.

### 2.3 Explore and Map
- Search for destinations and places in Taiwan.
- Browse places based on categories.
- Save favorite places.
- View locations on the map.
- Open Google Maps for directions.
- Add selected places to the trip itinerary.

### 2.4 Expense Management (Split Bill)
- Record trip expenses.
- Track who paid for each expense.
- Select members participating in an expense.
- Calculate individual shares.
- View payment balances and settlement information.

### 2.5 Group Chat and Collaboration
- Communicate with other trip members.
- Join trips using invitation codes.
- Share trip-related information.
- Synchronize group messages and supported trip information through the server.

## 3. Technologies Used

- **Programming Language:** Java
- **GUI Framework:** Java Swing
- **Development Environment:** Visual Studio Code
- **Networking:** Java Socket Programming
- **Map and Location Services:** OpenStreetMap and Nominatim
- **External Navigation:** Google Maps

## 4. Project Structure

The project contains the following main Java source files:

| File | Description |
|---|---|
| `NaviGo.java` | Main application window and navigation |
| `MapPanel.java` | Explore and map interface |
| `GoogleMapsService.java` | Map, location search, and navigation services |
| `CalendarPanel.java` | Calendar and itinerary management |
| `SplitBill.java` | Expense tracking and bill splitting |
| `GroupPage.java` | Group collaboration interface |
| `TripGroup.java` | Group trip information and data |
| `ServerConnection.java` | Client-side server connection |
| `ChatServer.java` | Server-side communication and synchronization |
| `Protocol.java` | Communication message definitions |
| `Theme.java` | Application colors and UI styling |
| `Navigator.java` | Navigation interface and page definitions |

Additional Java files and required resources are included in the repository.

## 5. Requirements

To compile and run NaviGo, you need:

- Java Development Kit (JDK).
- Java compiler (`javac`).
- Java Runtime (`java`).

A compatible Java version must be installed on your computer.

## 6. How to Run the Application

### Step 1: Download the Project

Clone the repository or download the source code from GitHub.

### Step 2: Open the Project Folder

Open the project directory in Visual Studio Code or a terminal.

Make sure all Java source files are accessible from the same directory.

### Step 3: Compile the Java Files

Open the terminal and execute:

```bash
javac *.java
```

This compiles the Java source files and generates the corresponding `.class` files.

### Step 4: Start the Server

Open a terminal and execute:

```bash
java ChatServer
```

The server uses the default port defined in `Protocol.java`.

Keep the server running while using the application.

### Step 5: Start the NaviGo Application

Open another terminal in the same project directory and execute:

```bash
java NaviGo
```

The NaviGo desktop application should now launch.

### Step 6: Connect to the Server

When prompted, enter your username and server connection information.

For a local demonstration on the same computer, use:

- **Server IP:** `localhost`
- **Port:** The default port defined in `Protocol.java`

For multiple computers on the same network, use the server computer's local IP address instead of `localhost`.

## 7. Notes

- The server must be running before users can access online group collaboration features.
- For multiple users to connect, they must use the same server computer and port.
- Some features, such as map searching and external navigation, require an internet connection.
- Some application data is maintained in memory and may not persist after the application closes.
- The `.class` files are compiled versions of the Java source code and are not required if the project is compiled again using `javac`.

## 8. Project Purpose

NaviGo aims to simplify group travel planning by integrating trip scheduling, destination exploration, expense management, and group communication into one desktop application.

Instead of switching between multiple applications, users can manage their group travel information through a single platform.

---

**Project Name:** NaviGo  
**Project Type:** Java Desktop Application  
**Course:** Object-Oriented Programming II
