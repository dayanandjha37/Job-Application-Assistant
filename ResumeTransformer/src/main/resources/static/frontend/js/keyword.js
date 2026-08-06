/* ============================================
   KEYWORD ANALYSIS PAGE
============================================ */

/* ============================================
   CLEAR EXTRACTION
============================================ */

function clearKeywordExtraction() {

    document.getElementById("keywordJD").value = "";

    document.getElementById("keywordResult").innerHTML =
        "No keywords extracted.";

}

/* ============================================
   EXTRACT KEYWORDS
============================================ */

async function extractKeywords() {

    const jd = document.getElementById("keywordJD")?.value;

    if (!jd) {

        showToast("Paste Job Description", "error");

        return;

    }

    try {

        showLoader();

        const response = await fetch(API_BASE + "/api/keywords/extract", {

            method: "POST",

            headers: {
                "Content-Type": "text/plain"
            },

            body: jd

        });

        hideLoader();

        if (!response.ok) {

            showToast("Unable to extract keywords", "error");

            return;

        }

        const keywords = await response.json();

        const list = document.getElementById("keywordResult");

        if (!list)
            return;

        list.innerHTML = "";

        if (!keywords || keywords.length === 0) {

            list.innerHTML = "No keywords extracted.";

            return;

        }

        keywords.forEach(keyword => {

            const tag = document.createElement("span");

            tag.className = "keyword";

            tag.innerHTML = keyword;

            list.appendChild(tag);

        });

        showToast("Keywords extracted");

    } catch (e) {

        hideLoader();

        showToast("Unable to extract keywords", "error");

    }

}

/* ============================================
   ANALYZE (GAP ANALYSIS)
============================================ */

async function analyzeKeywords() {

    const phone =
        document.getElementById("analysisPhone").value;

    const jd =
        document.getElementById("analysisJD").value;

    if (phone === "" || jd === "") {

        showToast("Please enter all fields", "error");

        return;

    }

    try {

        showLoader();

        const response = await fetch(API_BASE + "/api/keywords/analyze", {

            method: "POST",

            headers: {
                "Content-Type": "application/json"
            },

            body: JSON.stringify({
                phoneNumber: phone,
                jobDescription: jd
            })

        });

        hideLoader();

        if (!response.ok) {

            throw new Error();

        }

        const result = await response.json();

        renderKeywordAnalysis(result);

        showToast("Analysis Completed");

    } catch (e) {

        hideLoader();

        showToast("Unable to analyze keywords", "error");

    }

}

/* ============================================
   RESULT
============================================ */

function renderKeywordAnalysis(result) {

    const matched = document.getElementById("matchedKeywords");

    const missing = document.getElementById("missingKeywords");

    matched.innerHTML = "";

    missing.innerHTML = "";

    if (result.matchedKeywords) {

        result.matchedKeywords.forEach(skill => {

            matched.innerHTML +=
                `<span class="keyword matched">${skill}</span>`;

        });

    }

    if (result.missingKeywords) {

        result.missingKeywords.forEach(skill => {

            missing.innerHTML +=
                `<span class="keyword missing">${skill}</span>`;

        });

    }

    if (!result.matchedKeywords || result.matchedKeywords.length === 0)
        matched.innerHTML = "No data";

    if (!result.missingKeywords || result.missingKeywords.length === 0)
        missing.innerHTML = "No data";

}
