"use strict";
const App = { campus: "vellore" };
const localStore = {
  get: (key, fallback) => localStorage.getItem(key) ?? fallback,
  set: (key, value) => localStorage.setItem(key, value),
};
const api = (cmd, args) => window.__TAURI__.core.invoke(cmd, args || {});
const showCampus = (campus) => {
  App.campus = campus;
  for (const id of ["vellore","chennai"]) {
    const tab = document.getElementById(id);
    tab.setAttribute("aria-pressed",String(campus === id));
    tab.onclick = () => showCampus(id);
  }
  document.querySelector("main").replaceChildren(screenMap(null));
};
const mode = document.getElementById("mode");
function renderPreview() {
  applyTheme();
  mode.textContent = Look.isDark() ? "Light mode" : "Dark mode";
  showCampus(App.campus);
}
mode.onclick = () => {
  localStore.set("theme", Look.isDark() ? "light" : "dark");
  renderPreview();
};
renderPreview();
