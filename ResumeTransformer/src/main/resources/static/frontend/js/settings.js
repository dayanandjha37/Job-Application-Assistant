/* ============================================
   SETTINGS PAGE
============================================ */

window.addEventListener("load", loadSettings);

/* ============================================
   SAVE
============================================ */

function saveSettings() {

    const settings = {

        backendUrl:
            document.getElementById("backendUrl").value,

        template:
            document.getElementById("defaultTemplate").value,

        phone:
            document.getElementById("defaultPhone").value,

        aiProvider:
            document.getElementById("aiProvider").value,

        model:
            document.getElementById("modelName").value,

        theme:
            document.getElementById("theme").value,

        keyword:
            document.getElementById("enableKeyword").checked,

        ats:
            document.getElementById("enableATS").checked,

        rewrite:
            document.getElementById("enableResumeRewrite").checked,

        dark:
            document.getElementById("enableDarkMode").checked

    };

    localStorage.setItem(
        "jobAssistantSettings",
        JSON.stringify(settings)
    );

    API_BASE = settings.backendUrl;

    showToast("Settings Saved Successfully");

}

/* ============================================
   LOAD
============================================ */

function loadSettings() {

    const data = localStorage.getItem("jobAssistantSettings");

    if (!data)
        return;

    const settings = JSON.parse(data);

    document.getElementById("backendUrl").value =
        settings.backendUrl || "http://localhost:8080";

    document.getElementById("defaultTemplate").value =
        settings.template || "modern";

    document.getElementById("defaultPhone").value =
        settings.phone || "";

    document.getElementById("aiProvider").value =
        settings.aiProvider || "OpenAI";

    document.getElementById("modelName").value =
        settings.model || "";

    document.getElementById("theme").value =
        settings.theme || "light";

    document.getElementById("enableKeyword").checked =
        settings.keyword || false;

    document.getElementById("enableATS").checked =
        settings.ats || false;

    document.getElementById("enableResumeRewrite").checked =
        settings.rewrite || false;

    document.getElementById("enableDarkMode").checked =
        settings.dark || false;

}

/* ============================================
   RESET
============================================ */

function resetSettings() {

    localStorage.removeItem("jobAssistantSettings");

    location.reload();

}
