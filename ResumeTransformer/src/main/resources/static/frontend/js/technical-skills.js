/* ============================================
   TECHNICAL SKILLS PAGE
============================================ */

let skillsList = [];

/* ============================================
   SAVE SKILL
============================================ */

async function saveTechnicalSkill() {

    const skillName = document.getElementById("skillName").value.trim();

    const category = document.getElementById("skillType").value;

    if (!skillName || !category) {

        showToast("Please enter skill name and category", "error");

        return;

    }

    /* The backend stores skills against a user. We need a phone number,
       taken from Personal Details (or the Settings default). */

    const phone =
        document.getElementById("phoneNumber")?.value ||

        document.getElementById("defaultPhone")?.value || "";

    if (!phone) {

        showToast("Save Personal Details with a phone number first", "error");

        return;

    }

    const duplicate = skillsList.some(item =>

        item.skillName?.toLowerCase() === skillName.toLowerCase()

        && item.skillType === category

    );

    if (duplicate) {

        showToast("Skill already exists", "error");

        return;

    }

    /* The backend expects a List<TechnicalSkillDTO> with fields
       { skillName, category (SkillType enum), phoneNumber }. */

    const payload = [{

        skillName: skillName,

        category: category,

        phoneNumber: phone

    }];

    try {

        showLoader();

        const response = await fetch(API_BASE + "/api/technical-skills/create", {

            method: "POST",

            headers: {
                "Content-Type": "application/json"
            },

            body: JSON.stringify(payload)

        });

        hideLoader();

        if (!response.ok) {

            showToast("Unable to save skill", "error");

            return;

        }

        let saved;

        try {

            saved = await response.json();

        } catch {

            saved = payload;

        }

        /* The API returns a List<TechnicalSkills>. Merge it in. */

        if (Array.isArray(saved)) {

            skillsList.push(...saved);

        } else {

            skillsList.push(saved);

        }

        renderSkillsTable();

        clearSkillForm();

        showToast("Skill added successfully");

    } catch (error) {

        hideLoader();

        console.error(error);

        showToast("Server Error", "error");

    }

}

/* ============================================
   TABLE
============================================ */

function renderSkillsTable() {

    const tbody = document.getElementById("skillsTableBody");

    if (skillsList.length === 0) {

        tbody.innerHTML = `
            <tr>
                <td colspan="3" style="text-align:center">
                    No skills added.
                </td>
            </tr>
        `;

        return;

    }

    tbody.innerHTML = "";

    skillsList.forEach((item, index) => {

        tbody.innerHTML += `
            <tr>
                <td>${item.skillName}</td>
                <td>${item.skillType}</td>
                <td>
                    <button class="delete-btn" onclick="deleteSkill(${index})">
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

function deleteSkill(index) {

    if (!confirm("Delete this skill?")) {

        return;

    }

    skillsList.splice(index, 1);

    renderSkillsTable();

}

/* ============================================
   RESET
============================================ */

function clearSkillForm() {

    document.getElementById("skillName").value = "";

    document.getElementById("skillType").selectedIndex = 0;

}

/* ============================================
   LOAD SKILLS
============================================ */

async function loadSkills() {

    /*

    try {

        const response = await fetch(API_BASE + "/api/technical-skills");

        if(response.ok){

            skillsList = await response.json();

            renderSkillsTable();

        }

    } catch(e){

        console.error(e);

    }

    */

}

renderSkillsTable();
