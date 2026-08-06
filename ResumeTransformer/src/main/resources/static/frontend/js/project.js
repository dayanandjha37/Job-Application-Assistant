/* ============================================
   PROJECTS PAGE
============================================ */

let projectList = [];

/* ============================================
   SAVE PROJECT
============================================ */

async function saveProject() {

    const phone =
        document.getElementById("phoneNumber")?.value ||

        document.getElementById("defaultPhone")?.value || "";

    const project = {

        projectName:
            document.getElementById("projectName").value,

        technologies:
            document.getElementById("technologies").value,

        highlights:
            document.getElementById("highlights").value,

        phoneNumber: phone

    };

    if (
        project.projectName === "" ||
        project.technologies === ""
    ) {

        showToast("Please enter project details", "error");

        return;

    }

    if (!phone) {

        showToast("Save Personal Details with a phone number first", "error");

        return;

    }

    try {

        showLoader();

        const response = await fetch(API_BASE + "/api/projects", {

            method: "POST",

            headers: {
                "Content-Type": "application/json"
            },

            body: JSON.stringify([project])

        });

        hideLoader();

        if (response.ok) {

            projectList.push(project);

            renderProjects();

            clearProjectForm();

            showToast("Project saved successfully");

        } else {

            showToast("Unable to save project", "error");

        }

    } catch (e) {

        hideLoader();

        showToast("Server Error", "error");

    }

}

/* ============================================
   TABLE
============================================ */

function renderProjects() {

    const tbody = document.getElementById("projectTableBody");

    if (projectList.length === 0) {

        tbody.innerHTML = `
            <tr>
                <td colspan="4" style="text-align:center">
                    No projects added.
                </td>
            </tr>
        `;

        return;

    }

    tbody.innerHTML = "";

    projectList.forEach((project, index) => {

        tbody.innerHTML += `
            <tr>
                <td>${project.projectName}</td>
                <td>${project.technologies}</td>
                <td>${project.highlights}</td>
                <td>
                    <button class="delete-btn" onclick="deleteProject(${index})">
                        Delete
                    </button>
                </td>
            </tr>
        `;

    });

}

/* ============================================
   DELETE
============================================ */

function deleteProject(index) {

    if (!confirm("Delete this project?")) {

        return;

    }

    projectList.splice(index, 1);

    renderProjects();

}

/* ============================================
   RESET
============================================ */

function clearProjectForm() {

    document.getElementById("projectName").value = "";

    document.getElementById("technologies").value = "";

    document.getElementById("highlights").value = "";

}

/* ============================================
   FUTURE GET API
============================================ */

async function loadProjects() {

    /* GET /api/projects/user/{phoneNumber} */

}
