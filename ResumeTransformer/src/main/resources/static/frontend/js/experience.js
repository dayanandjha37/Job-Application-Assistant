/* ============================================
   EXPERIENCE PAGE
============================================ */

let experienceList = [];

/* ============================================
   SAVE EXPERIENCE
============================================ */

async function saveExperience() {

    const phone =
        document.getElementById("phoneNumber")?.value ||

        document.getElementById("defaultPhone")?.value || "";

    const experience = {

        company:
            document.getElementById("company").value,

        position:
            document.getElementById("position").value,

        startingMonthYear:
            document.getElementById("startingMonthYear").value,

        endingMonthYear:
            document.getElementById("endingMonthYear").value,

        placeOfCompany:
            document.getElementById("placeOfCompany").value,

        goldenSourceOfTruth:
            document.getElementById("goldenSourceOfTruth").value,

        phoneNumber: phone

    };

    if (
        experience.company === "" ||
        experience.position === ""
    ) {

        showToast("Company and Position are required", "error");

        return;

    }

    if (!phone) {

        showToast("Save Personal Details with a phone number first", "error");

        return;

    }

    try {

        showLoader();

        const response = await fetch(API_BASE + "/api/experiences/create", {

            method: "POST",

            headers: {
                "Content-Type": "application/json"
            },

            body: JSON.stringify([experience])

        });

        hideLoader();

        if (response.ok) {

            experienceList.push(experience);

            renderExperienceTable();

            clearExperienceForm();

            showToast("Experience Saved Successfully");

        } else {

            showToast("Unable to save experience", "error");

        }

    } catch (e) {

        hideLoader();

        showToast("Server Error", "error");

    }

}

/* ============================================
   TABLE
============================================ */

function renderExperienceTable() {

    const tbody = document.getElementById("experienceTableBody");

    if (experienceList.length === 0) {

        tbody.innerHTML = `
            <tr>
                <td colspan="5" style="text-align:center">
                    No Experience Added
                </td>
            </tr>
        `;

        return;

    }

    tbody.innerHTML = "";

    experienceList.forEach((item, index) => {

        tbody.innerHTML += `
            <tr>
                <td>${item.company}</td>
                <td>${item.position}</td>
                <td>${item.startingMonthYear} - ${item.endingMonthYear}</td>
                <td>${item.placeOfCompany}</td>
                <td>
                    <button class="delete-btn" onclick="deleteExperience(${index})">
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

function deleteExperience(index) {

    if (!confirm("Delete this experience?")) {

        return;

    }

    experienceList.splice(index, 1);

    renderExperienceTable();

}

/* ============================================
   RESET
============================================ */

function clearExperienceForm() {

    document.getElementById("company").value = "";

    document.getElementById("position").value = "";

    document.getElementById("startingMonthYear").value = "";

    document.getElementById("endingMonthYear").value = "";

    document.getElementById("placeOfCompany").value = "";

    document.getElementById("goldenSourceOfTruth").value = "";

}

/* ============================================
   FUTURE GET API
============================================ */

async function loadExperiences() {

    // Future GET endpoint

}
