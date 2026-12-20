const PAGE_SIZE = 25;
const imports = { INTERNAL: null, BANK: null };
let exceptionPage = 0;
let currentException = null;
let noticeTimer;

const elements = {
    apiStatus: document.getElementById("api-status"),
    apiStatusText: document.getElementById("api-status-text"),
    notice: document.getElementById("notice"),
    internalFile: document.getElementById("internal-file"),
    bankFile: document.getElementById("bank-file"),
    internalImportResult: document.getElementById("internal-import-result"),
    bankImportResult: document.getElementById("bank-import-result"),
    startReconciliation: document.getElementById("start-reconciliation"),
    pairStatus: document.getElementById("pair-status"),
    jobTitle: document.getElementById("run-title"),
    runCaption: document.getElementById("run-caption"),
    jobStatus: document.getElementById("job-status"),
    metricLines: document.getElementById("metric-lines"),
    metricMatches: document.getElementById("metric-matches"),
    metricExceptions: document.getElementById("metric-exceptions"),
    metricWritten: document.getElementById("metric-written"),
    exceptionRows: document.getElementById("exception-rows"),
    filterReason: document.getElementById("filter-reason"),
    filterStatus: document.getElementById("filter-status"),
    filterAge: document.getElementById("filter-age"),
    pageLabel: document.getElementById("page-label"),
    previousPage: document.getElementById("previous-page"),
    nextPage: document.getElementById("next-page"),
    resolveDialog: document.getElementById("resolve-dialog"),
    resolveForm: document.getElementById("resolve-form"),
    resolveAction: document.getElementById("resolve-action"),
    txnIdsField: document.getElementById("txn-ids-field"),
    resolveTxnIds: document.getElementById("resolve-txn-ids"),
    resolveNote: document.getElementById("resolve-note"),
    resolveError: document.getElementById("resolve-error")
};

async function request(url, options = {}) {
    let response;
    try {
        response = await fetch(url, options);
    } catch (error) {
        setApiStatus(false);
        throw error;
    }
    setApiStatus(true);
    const responseText = await response.text();
    let payload = null;
    if (responseText) {
        try {
            payload = JSON.parse(responseText);
        } catch {
            payload = responseText;
        }
    }

    if (!response.ok) {
        const detail = payload && typeof payload === "object"
            ? payload.detail || payload.message || payload.error
            : payload;
        throw new Error(detail || `Request failed with status ${response.status}`);
    }
    return payload;
}

function setApiStatus(connected) {
    elements.apiStatus.classList.toggle("api-offline", !connected);
    elements.apiStatusText.textContent = connected ? "Engine connected" : "Engine unavailable";
}

function showNotice(message, type = "success") {
    window.clearTimeout(noticeTimer);
    elements.notice.textContent = message;
    elements.notice.className = `notice notice-${type}`;
    elements.notice.hidden = false;
    noticeTimer = window.setTimeout(() => {
        elements.notice.hidden = true;
    }, 6500);
}

function formatNumber(value) {
    return Number(value || 0).toLocaleString();
}

function updatePairStatus() {
    const hasInternal = imports.INTERNAL !== null;
    const hasBank = imports.BANK !== null;
    elements.startReconciliation.disabled = !(hasInternal && hasBank);
    if (hasInternal && hasBank) {
        elements.pairStatus.textContent = "Both imports are ready. Start reconciliation when you are ready.";
    } else if (hasInternal || hasBank) {
        elements.pairStatus.textContent = "One file is ready. Import the other side to continue.";
    } else {
        elements.pairStatus.textContent = "Import both files to enable reconciliation.";
    }
}

async function importFile(source) {
    const input = source === "INTERNAL" ? elements.internalFile : elements.bankFile;
    const result = source === "INTERNAL"
        ? elements.internalImportResult
        : elements.bankImportResult;
    const button = source === "INTERNAL"
        ? document.getElementById("import-internal")
        : document.getElementById("import-bank");
    const file = input.files[0];
    if (!file) {
        showNotice(`Choose a ${source === "INTERNAL" ? "transactions" : "statement"} CSV first.`, "error");
        input.focus();
        return;
    }

    const originalLabel = button.textContent;
    button.disabled = true;
    button.textContent = "Importing...";
    result.textContent = `Uploading ${file.name}`;
    try {
        const formData = new FormData();
        formData.append("file", file);
        formData.append("source", source);
        const imported = await request("/imports", { method: "POST", body: formData });
        imports[source] = imported.importId;
        result.textContent = `${imported.filename} | import #${imported.importId}`;
        updatePairStatus();
        showNotice(`${source === "INTERNAL" ? "Internal records" : "Statement"} imported.`, "success");
    } catch (error) {
        result.textContent = "Import failed";
        showNotice(error.message, "error");
    } finally {
        button.disabled = false;
        button.textContent = originalLabel;
    }
}

function renderRun(status) {
    const state = String(status.status || "UNKNOWN").toUpperCase();
    elements.jobTitle.textContent = `Reconciliation #${status.jobId}`;
    elements.jobStatus.textContent = state;
    elements.jobStatus.className = `status-badge status-${state.toLowerCase()}`;
    elements.runCaption.textContent = status.finishedAt
        ? `Finished ${new Date(status.finishedAt).toLocaleString()}`
        : status.startedAt
            ? `Started ${new Date(status.startedAt).toLocaleString()}`
            : "Run created";
    elements.metricLines.textContent = formatNumber(status.statementLines);
    elements.metricMatches.textContent = formatNumber(status.matches);
    elements.metricExceptions.textContent = formatNumber(status.exceptions);
    elements.metricWritten.textContent = formatNumber(status.written);
}

async function loadLatestRun() {
    try {
        const latest = await request("/reconciliations/latest");
        if (latest) renderRun(latest);
    } catch (error) {
        showNotice(`Unable to load the latest reconciliation: ${error.message}`, "error");
    }
}

async function startReconciliation() {
    if (imports.INTERNAL === null || imports.BANK === null) return;
    const button = elements.startReconciliation;
    button.disabled = true;
    button.textContent = "Reconciling...";
    try {
        const params = new URLSearchParams({
            bankImportId: String(imports.BANK),
            internalImportId: String(imports.INTERNAL)
        });
        const started = await request(`/reconciliations?${params}`, { method: "POST" });
        renderRun({ jobId: started.jobId, status: started.status });

        let status;
        for (let attempt = 0; attempt < 120; attempt++) {
            status = await request(`/reconciliations/${started.jobId}`);
            renderRun(status);
            if (!["STARTING", "STARTED", "STOPPING", "UNKNOWN"].includes(status.status)) break;
            await new Promise(resolve => window.setTimeout(resolve, 1000));
        }
        if (!status || ["STARTING", "STARTED", "STOPPING", "UNKNOWN"].includes(status.status)) {
            throw new Error("The run is taking longer than expected. Refresh the latest run to check its status.");
        }
        if (status.status !== "COMPLETED") {
            throw new Error(`Reconciliation finished with status ${status.status}.`);
        }
        showNotice("Reconciliation completed. Review the exception queue below.", "success");
        exceptionPage = 0;
        await loadExceptions();
    } catch (error) {
        showNotice(error.message, "error");
    } finally {
        button.textContent = "Run reconciliation >";
        updatePairStatus();
    }
}

function exceptionFilterUrl() {
    const params = new URLSearchParams({
        page: String(exceptionPage),
        size: String(PAGE_SIZE)
    });
    if (elements.filterReason.value) params.set("reason", elements.filterReason.value);
    if (elements.filterStatus.value) params.set("status", elements.filterStatus.value);
    if (elements.filterAge.value !== "") params.set("olderThanDays", elements.filterAge.value);
    return `/exceptions?${params}`;
}

function appendCell(row, value, className = "") {
    const cell = document.createElement("td");
    if (className) cell.className = className;
    cell.textContent = value === null || value === undefined || value === "" ? "-" : String(value);
    row.append(cell);
    return cell;
}

function readableReason(reason) {
    return String(reason || "")
        .toLowerCase()
        .split("_")
        .map(part => part.charAt(0).toUpperCase() + part.slice(1))
        .join(" ");
}

function renderExceptions(exceptions) {
    elements.exceptionRows.replaceChildren();
    if (exceptions.length === 0) {
        const row = document.createElement("tr");
        const cell = document.createElement("td");
        cell.colSpan = 7;
        cell.className = "table-message";
        cell.textContent = "No exceptions found for these filters.";
        row.append(cell);
        elements.exceptionRows.append(row);
    } else {
        for (const exception of exceptions) {
            const row = document.createElement("tr");
            const caseCell = appendCell(row, `#${exception.id}`, "case-id");
            caseCell.dataset.label = "Case";
            const reasonCell = appendCell(row, readableReason(exception.reason));
            reasonCell.dataset.label = "Reason";
            const reasonTag = document.createElement("span");
            reasonTag.className = `reason-tag reason-${String(exception.reason).toLowerCase()}`;
            reasonTag.textContent = reasonCell.textContent;
            reasonCell.replaceChildren(reasonTag);
            const statementCell = appendCell(row, exception.statement_line_id);
            statementCell.dataset.label = "Statement line";
            const transactionCell = appendCell(row, exception.internal_txn_id);
            transactionCell.dataset.label = "Internal transaction";
            const openedCell = appendCell(row, exception.opened_at
                ? new Date(exception.opened_at).toLocaleString()
                : "-");
            openedCell.dataset.label = "Opened";
            const statusCell = appendCell(row, exception.status);
            statusCell.dataset.label = "Status";
            statusCell.classList.add("status-cell");

            const actionCell = document.createElement("td");
            actionCell.dataset.label = "Action";
            const resolveButton = document.createElement("button");
            resolveButton.type = "button";
            resolveButton.className = "button button-small button-quiet";
            resolveButton.textContent = "Resolve";
            resolveButton.dataset.exceptionId = exception.id;
            resolveButton.dataset.statementLineId = exception.statement_line_id || "";
            resolveButton.dataset.reason = exception.reason;
            resolveButton.setAttribute("aria-label", `Resolve exception ${exception.id}`);
            actionCell.append(resolveButton);
            row.append(actionCell);
            elements.exceptionRows.append(row);
        }
    }

    elements.pageLabel.textContent = `Page ${exceptionPage + 1}`;
    elements.previousPage.disabled = exceptionPage === 0;
    elements.nextPage.disabled = exceptions.length < PAGE_SIZE;
}

async function loadExceptions() {
    elements.exceptionRows.replaceChildren();
    const loadingRow = document.createElement("tr");
    const loadingCell = document.createElement("td");
    loadingCell.colSpan = 7;
    loadingCell.className = "table-message";
    loadingCell.textContent = "Loading exception queue...";
    loadingRow.append(loadingCell);
    elements.exceptionRows.append(loadingRow);
    try {
        const exceptions = await request(exceptionFilterUrl());
        renderExceptions(exceptions);
    } catch (error) {
        elements.exceptionRows.replaceChildren();
        const row = document.createElement("tr");
        const cell = document.createElement("td");
        cell.colSpan = 7;
        cell.className = "table-message table-error";
        cell.textContent = `Unable to load exceptions: ${error.message}`;
        row.append(cell);
        elements.exceptionRows.append(row);
    }
}

function updateResolutionFields() {
    const isManual = elements.resolveAction.value === "MATCH_MANUALLY";
    elements.txnIdsField.hidden = !isManual;
    elements.resolveTxnIds.required = isManual;
}

function openResolutionDialog(button) {
    currentException = {
        id: button.dataset.exceptionId,
        statementLineId: button.dataset.statementLineId
    };
    document.getElementById("resolve-case-id").textContent = `#${currentException.id}`;
    document.getElementById("resolve-line").textContent = currentException.statementLineId
        ? `Statement line ${currentException.statementLineId} | ${readableReason(button.dataset.reason)}`
        : `Internal transaction only | ${readableReason(button.dataset.reason)}`;
    elements.resolveAction.value = "WRITE_OFF";
    const manualOption = elements.resolveAction.querySelector('option[value="MATCH_MANUALLY"]');
    manualOption.disabled = !currentException.statementLineId;
    elements.resolveTxnIds.value = "";
    elements.resolveNote.value = "";
    elements.resolveError.hidden = true;
    updateResolutionFields();
    elements.resolveDialog.showModal();
}

elements.resolveForm.addEventListener("submit", async event => {
    event.preventDefault();
    if (!currentException) return;

    const action = elements.resolveAction.value;
    const transactionIds = elements.resolveTxnIds.value
        .split(",")
        .map(value => value.trim())
        .filter(Boolean)
        .map(Number);
    if (action === "MATCH_MANUALLY"
            && (transactionIds.length === 0
                || transactionIds.some(id => !Number.isSafeInteger(id) || id <= 0))) {
        elements.resolveError.textContent = "Enter one or more valid positive transaction IDs.";
        elements.resolveError.hidden = false;
        return;
    }

    const submit = document.getElementById("submit-resolution");
    submit.disabled = true;
    submit.textContent = "Saving...";
    elements.resolveError.hidden = true;
    try {
        await request(`/exceptions/${currentException.id}/resolve`, {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({
                action,
                note: elements.resolveNote.value.trim(),
                txnIds: action === "MATCH_MANUALLY" ? transactionIds : [],
                actor: "Demo analyst"
            })
        });
        elements.resolveDialog.close();
        showNotice(`Exception #${currentException.id} updated. The action was recorded in the audit trail.`);
        await loadExceptions();
    } catch (error) {
        elements.resolveError.textContent = error.message;
        elements.resolveError.hidden = false;
    } finally {
        submit.disabled = false;
        submit.textContent = "Apply resolution";
    }
});

document.getElementById("import-internal").addEventListener("click", () => importFile("INTERNAL"));
document.getElementById("import-bank").addEventListener("click", () => importFile("BANK"));
elements.startReconciliation.addEventListener("click", startReconciliation);
document.getElementById("refresh-exceptions").addEventListener("click", () => loadExceptions());
elements.filterReason.addEventListener("change", () => {
    exceptionPage = 0;
    loadExceptions();
});
elements.filterStatus.addEventListener("change", () => {
    exceptionPage = 0;
    loadExceptions();
});
elements.filterAge.addEventListener("change", () => {
    exceptionPage = 0;
    loadExceptions();
});
elements.previousPage.addEventListener("click", () => {
    if (exceptionPage > 0) {
        exceptionPage--;
        loadExceptions();
    }
});
elements.nextPage.addEventListener("click", () => {
    exceptionPage++;
    loadExceptions();
});
elements.exceptionRows.addEventListener("click", event => {
    const button = event.target.closest("button[data-exception-id]");
    if (button) openResolutionDialog(button);
});
elements.resolveAction.addEventListener("change", updateResolutionFields);
document.getElementById("close-dialog").addEventListener("click", () => elements.resolveDialog.close());
document.getElementById("cancel-resolution").addEventListener("click", () => elements.resolveDialog.close());

loadLatestRun();
loadExceptions();
