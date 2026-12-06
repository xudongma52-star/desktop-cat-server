const desktopCatApi = {
  onPanelRequest(listener) {
    bridge.on("desktop-cat:panel-request", (_, request) => listener(request));
  },
  panelPrepared() {
    window.chrome.webview.postMessage(JSON.stringify({type:"panel-prepared"}));
  },
  activityPanelReady(serial, error) {
    window.chrome.webview.postMessage(JSON.stringify({type:"panel-ready", serial, error}));
  },
  openListening() {
    return bridge.invoke("desktop-cat:open-listening");
  },
  getListening() {
    return bridge.invoke("desktop-cat:get-listening");
  },
  setListeningOptions(options) {
    return bridge.invoke("desktop-cat:set-listening-options", options);
  },
  startListening() {
    return bridge.invoke("desktop-cat:start-listening");
  },
  stopListening() {
    return bridge.invoke("desktop-cat:stop-listening");
  },
  clearListening() {
    return bridge.invoke("desktop-cat:clear-listening");
  },
  retryListening(id) {
    return bridge.invoke("desktop-cat:retry-listening", id);
  },
  openKnowledgeSource(recordId) {
    return bridge.invoke("desktop-cat:open-knowledge-source", recordId);
  },
  onListeningChanged(listener) {
    const wrapped = (_event, state) => listener(state);
    bridge.on("desktop-cat:listening-changed", wrapped);
    return () => bridge.removeListener("desktop-cat:listening-changed", wrapped);
  },
  setIgnoreMouseEvents(ignore) {
    bridge.send("desktop-cat:set-ignore-mouse-events", ignore);
  },
  moveWindowBy(deltaX, deltaY) {
    bridge.send("desktop-cat:move-window-by", deltaX, deltaY);
  },
  setMovementPaused(paused) {
    bridge.send("desktop-cat:set-movement-paused", paused);
  },
  setActivityPanelOpen(open) {
    return bridge.invoke("desktop-cat:set-activity-panel-open", open);
  },
  getActivity() {
    return bridge.invoke("desktop-cat:get-activity");
  },
  getCompanionInfo() {
    return bridge.invoke("desktop-cat:get-companion-info");
  },
  getCatProfile() {
    return bridge.invoke("desktop-cat:get-profile");
  },
  createCapture(content, image) {
    return bridge.invoke("desktop-cat:create-capture", content, image);
  },
  completeReminder(reminderId, version) {
    return bridge.invoke("desktop-cat:complete-reminder", reminderId, version);
  },
  requestActivity(activityId) {
    return bridge.invoke("desktop-cat:request-activity", activityId);
  },
  onActivityChanged(listener) {
    const wrappedListener = (_event, snapshot) => listener(snapshot);
    bridge.on("desktop-cat:activity-changed", wrappedListener);
    return () => bridge.removeListener("desktop-cat:activity-changed", wrappedListener);
  },
  onCatProfileChanged(listener) {
    const wrappedListener = (_event, profile) => listener(profile);
    bridge.on("desktop-cat:profile-changed", wrappedListener);
    return () => bridge.removeListener("desktop-cat:profile-changed", wrappedListener);
  },
  onReminderDue(listener) {
    const wrappedListener = (_event, reminder) => listener(reminder);
    bridge.on("desktop-cat:reminder-due", wrappedListener);
    return () => bridge.removeListener("desktop-cat:reminder-due", wrappedListener);
  }
};
Object.defineProperty(window,"desktopCat",{value:Object.freeze(desktopCatApi)});
