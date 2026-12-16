# Module threekt-input

Platform-independent keyboard, mouse, pen, touch, wheel and gamepad input, with the browser's conventions on every
platform: keys are named by `KeyboardEvent.code` and `KeyboardEvent.key`, buttons and wheel deltas follow Pointer
Events and wheel events, and gamepads follow the standard gamepad layout of the Gamepad API.

- `InputSource` delivers keys and focus changes, and `InputSurface`, such as a canvas or a window, also delivers
  pointer, wheel and context-menu input, sets the cursor and locks the pointer for first-person views.
- `InputListener` receives the events; each of its methods does nothing unless overridden. `InputCallbacks`
  forwards them to functions, which JavaScript and TypeScript need because they cannot implement Kotlin interfaces.
- `InputState` keeps the held keys and buttons, the pointer position and the movement and wheel since the last
  frame, for code that polls input once per frame, such as first-person and fly cameras.
- Browser: `DomInputSurface` adapts the pointer, wheel and pointer-lock events of an element, and `DomInputSource`
  the key and focus events of a target such as `window`.
- JVM: `GlfwInputSurface` adapts a GLFW window's mouse, wheel, keyboard and focus callbacks, and `GlfwKeys`
  translates GLFW keys, buttons and cursors. The module only compiles against LWJGL's `lwjgl-glfw`; applications
  that use it add that module and its natives.

Gamepads are polled: a `GamepadSource` reads them on each `update()`, once per frame, and tells its
`GamepadListener`s (or `GamepadCallbacks` from JavaScript) about connections and button presses. Each `Gamepad`
gives its `GamepadButton`s, with analog triggers, its `GamepadAxis` sticks with a radial dead zone, the buttons
pressed or released since the previous update, and its raw values for joysticks without a standard layout.
`GamepadSource.vibrate` plays a `GamepadRumble` on the main and trigger motors where the platform can.

- Browser: `DomGamepadSource` over `navigator.getGamepads()`, with vibration through `vibrationActuator` in
  Chromium browsers. The API exists only in secure contexts, and a gamepad appears after one of its buttons is
  pressed.
- JVM: `GlfwGamepadSource` over GLFW's joysticks, with the SDL controller database GLFW embeds and
  `updateMappings` for newer controllers. GLFW cannot vibrate; a future SDL source can implement the same API.

Text entry is not covered: `KeyInput.key` gives the shifted character of letters only on GLFW.

```kotlin
val state = InputState()
surface.addInputListener(state)
// Each frame:
if (state.isKeyDown("KeyW")) moveForward()
turn(state.movementX, state.movementY)
state.endFrame()
```

npm: `threekt/input`. Gradle: `:engine:input`.
