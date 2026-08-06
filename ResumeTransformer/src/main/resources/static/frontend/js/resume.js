/* ============================================
   RESUME GENERATOR PAGE
============================================ */

/* ============================================
   GENERATE RESUME
============================================ */

async function generateResume() {

    const phone =
        document.getElementById("resumePhone").value;

    const jd =
        document.getElementById("jobDescription").value;

    const template =
        document.getElementById("resumeTemplate").value;

    if (phone === "" || jd === "") {

        showToast("Please enter all required fields", "error");

        return;

    }

    document.getElementById("generationStatus").innerHTML = "Generating...";

    document.getElementById("selectedTemplate").innerHTML = template;

    try {

        showLoader();

        const response = await fetch(

            API_BASE +
            "/api/resume/generate?phoneNumber=" +
            encodeURIComponent(phone) +
            "&description=" +
            encodeURIComponent(jd),

            {
                method: "POST"
            }

        );

        hideLoader();

        if (response.ok) {

            document.getElementById("generationStatus").innerHTML = "Completed";

            document.getElementById("generatedResume").innerHTML = "resume.pdf";

            enableDownloads();

            showToast("Resume Generated Successfully");

        } else {

            throw new Error();

        }

    } catch (e) {

        hideLoader();

        document.getElementById("generationStatus").innerHTML = "Failed";

        showToast("Unable to generate resume", "error");

    }

}

/* ============================================
   ENABLE DOWNLOADS
============================================ */

function enableDownloads() {

    document.getElementById("downloadPdf").disabled = false;

    document.getElementById("downloadLatex").disabled = false;

    document.getElementById("downloadTypst").disabled = false;

}

/* ============================================
   RESET
============================================ */

function clearResumeForm() {

    document.getElementById("resumePhone").value = "";

    document.getElementById("jobDescription").value = "";

    document.getElementById("resumeTemplate").selectedIndex = 0;

    document.getElementById("generationStatus").innerHTML = "Waiting...";

    document.getElementById("selectedTemplate").innerHTML = "Modern";

    document.getElementById("generatedResume").innerHTML = "Not Generated";

    document.getElementById("downloadPdf").disabled = true;

    document.getElementById("downloadLatex").disabled = true;

    document.getElementById("downloadTypst").disabled = true;

}

/* ============================================
   DOWNLOAD BUTTONS
============================================ */

document.addEventListener("DOMContentLoaded", () => {

    document.getElementById("downloadPdf")
        .addEventListener("click", () => {

            showToast("PDF download will be available soon.");

        });

    document.getElementById("downloadLatex")
        .addEventListener("click", () => {

            showToast("LaTeX download will be available soon.");

        });

    document.getElementById("downloadTypst")
        .addEventListener("click", () => {

            showToast("Typst download will be available soon.");

        });

});
