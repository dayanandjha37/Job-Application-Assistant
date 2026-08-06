/* ============================================
   EDUCATION PAGE
============================================ */

let educationList = [];

/* ============================================
   SAVE EDUCATION
============================================ */

async function saveEducation() {

    const phone =
        document.getElementById("phoneNumber")?.value ||

        document.getElementById("defaultPhone")?.value || "";

    const education = {

        nameOfInstitution:
            document.getElementById("institutionName").value,

        courseName:
            document.getElementById("courseName").value,

        completedMonthYear:
            document.getElementById("completedMonthYear").value,

        placeOfInstitution:
            document.getElementById("institutionLocation").value,

        phoneNumber: phone

    };

    if (
        education.nameOfInstitution === "" ||
        education.courseName === ""
    ) {

        showToast("Please fill all required fields", "error");

        return;

    }

    if (!phone) {

        showToast("Save Personal Details with a phone number first", "error");

        return;

    }

    try {

        showLoader();

        const response = await fetch(API_BASE + "/edu/save", {

            method: "POST",

            headers: {
                "Content-Type": "application/json"
            },

            body: JSON.stringify(education)

        });

        hideLoader();

        if (response.ok) {

            educationList.push(education);

            renderEducationTable();

            clearEducationForm();

            showToast("Education saved successfully");

        } else {

            showToast("Unable to save education", "error");

        }

    } catch (e) {

        hideLoader();

        showToast("Server Error", "error");

    }

}

/* ============================================
   TABLE
============================================ */

function renderEducationTable() {

    const tbody = document.getElementById("educationTableBody");

    if (educationList.length === 0) {

        tbody.innerHTML = `
            <tr>
                <td colspan="4" style="text-align:center">
                    No education records added.
                </td>
            </tr>
        `;

        return;

    }

    tbody.innerHTML = "";

    educationList.forEach(item => {

        tbody.innerHTML += `
            <tr>
                <td>${item.nameOfInstitution}</td>
                <td>${item.courseName}</td>
                <td>${item.completedMonthYear}</td>
                <td>${item.placeOfInstitution}</td>
            </tr>
        `;

    });

}

/* ============================================
   RESET
============================================ */

function clearEducationForm() {

    document.getElementById("institutionName").value = "";

    document.getElementById("courseName").value = "";

    document.getElementById("completedMonthYear").value = "";

    document.getElementById("institutionLocation").value = "";

}

/* ============================================
   FUTURE
============================================ */

async function loadEducation() {

    // Future GET API

}
