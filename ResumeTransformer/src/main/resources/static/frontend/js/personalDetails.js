/* ============================================
   PERSONAL DETAILS PAGE
============================================ */

async function saveUserDetails() {

    const user = {

        name: document.getElementById("name").value,

        email: document.getElementById("email").value,

        phoneNumber: document.getElementById("phoneNumber").value,

        linkedin: document.getElementById("linkedin").value,

        github: document.getElementById("github").value,

        placeOfLiving: document.getElementById("placeOfLiving").value

    };

    if (
        user.name === "" ||
        user.email === "" ||
        user.phoneNumber === ""
    ) {

        showToast("Please fill mandatory fields", "error");

        return;

    }

    try {

        showLoader();

        const response = await fetch(API_BASE + "/user/save", {

            method: "POST",

            headers: {
                "Content-Type": "application/json"
            },

            body: JSON.stringify(user)

        });

        hideLoader();

        if (response.ok) {

            showToast("Personal details saved successfully");

        } else {

            showToast("Unable to save details", "error");

        }

    } catch (e) {

        hideLoader();

        showToast("Server error", "error");

    }

}

/* ============================================
   RESET FORM
============================================ */

function clearProfileForm() {

    document.getElementById("name").value = "";

    document.getElementById("email").value = "";

    document.getElementById("phoneNumber").value = "";

    document.getElementById("linkedin").value = "";

    document.getElementById("github").value = "";

    document.getElementById("placeOfLiving").value = "";

}

/* ============================================
   LOAD USER (Future)
============================================ */

async function loadUser() {

    // Future GET API

}
