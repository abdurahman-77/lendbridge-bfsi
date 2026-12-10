// LendBridge operations console. Plain JS, no build step, no third-party code (CSP: script-src 'self').
(() => {
  "use strict";

  const $ = (id) => document.getElementById(id);
  const state = { token: null, role: "ADMIN", current: null };

  const STATIONS = [
    { key: "intake", name: "Intake", detail: "Application captured" },
    { key: "kyc", name: "e-KYC", detail: "Identity check" },
    { key: "bureau", name: "Credit bureau", detail: "CRIB-style report" },
    { key: "decision", name: "Decision", detail: "Rules and review" },
    { key: "core", name: "Core banking", detail: "Account and payout" },
  ];

  const TONE = {
    DISBURSED: "ok", KYC_VERIFIED: "ok", APPROVED: "ok", SUBMITTED: "wait",
    KYC_PENDING: "wait", DISBURSEMENT_PENDING: "wait", MANUAL_REVIEW: "wait",
    KYC_FAILED: "stop", REJECTED: "stop",
  };

  const LABEL = {
    SUBMITTED: "Submitted", KYC_PENDING: "Waiting for e-KYC", KYC_VERIFIED: "Identity verified",
    KYC_FAILED: "Identity failed", APPROVED: "Approved", REJECTED: "Rejected",
    MANUAL_REVIEW: "Needs review", DISBURSEMENT_PENDING: "Payout unconfirmed", DISBURSED: "Disbursed",
  };

  const REASON = {
    A00_RULES_PASSED: "All credit rules passed", R01_ARREARS: "Arrears on an existing facility",
    R02_LOW_SCORE: "Credit score below the minimum", M01_BORDERLINE_SCORE: "Borderline credit score",
    M02_HIGH_DTI: "Instalment above 40% of income", M03_THIN_FILE: "No credit history at the bureau",
    M04_BUREAU_UNAVAILABLE: "Credit bureau was unavailable",
  };

  const lkr = new Intl.NumberFormat("en-LK", { maximumFractionDigits: 0 });
  const when = new Intl.DateTimeFormat("en-GB", { dateStyle: "medium", timeStyle: "medium", timeZone: "Asia/Colombo" });

  function el(tag, props = {}, ...children) {
    const node = document.createElement(tag);
    for (const [k, v] of Object.entries(props)) {
      if (k === "dataset") Object.assign(node.dataset, v);
      else if (k in node) node[k] = v;
      else node.setAttribute(k, v);
    }
    for (const c of children) node.append(c instanceof Node ? c : document.createTextNode(c ?? ""));
    return node;
  }

  // ---------------------------------------------------------------- auth
  async function signIn(role) {
    state.role = role;
    $("session-state").textContent = "Signing in…";
    try {
      const res = await fetch(`/dev/token?role=${encodeURIComponent(role)}&subject=console.${role.toLowerCase()}`, { method: "POST" });
      if (!res.ok) throw new Error(res.status === 404 ? "Demo sign-in is off in this environment" : `Sign-in failed (${res.status})`);
      state.token = (await res.json()).access_token;
      $("session-state").textContent = "Demo token, valid 1 hour";
    } catch (e) {
      state.token = null;
      $("session-state").textContent = e.message;
    }
    loadQueue();
  }

  async function api(path, options = {}) {
    const headers = { Accept: "application/json", ...(options.headers || {}) };
    if (state.token) headers.Authorization = `Bearer ${state.token}`;
    if (options.body) headers["Content-Type"] = "application/json";
    const res = await fetch(path, { ...options, headers });
    const text = await res.text();
    const body = text ? JSON.parse(text) : null;
    if (!res.ok) {
      const msg = res.status === 401 ? "Sign in again: the session has expired."
        : res.status === 403 ? "This role is not allowed to do that. Switch role at the top right."
        : body?.errors ? body.errors.map((e) => `${e.field}: ${e.message}`).join("; ")
        : body?.detail || `Request failed (${res.status})`;
      throw Object.assign(new Error(msg), { status: res.status });
    }
    return body;
  }

  // ---------------------------------------------------------------- intake
  function freshNic() {
    const head = String(Math.floor(100000 + Math.random() * 899999));
    $("nic").value = `${head}${$("scenario").value}V`;
  }

  async function submitApplication(ev) {
    ev.preventDefault();
    const form = ev.target;
    const msg = $("form-msg");
    msg.textContent = ""; msg.className = "msg";
    if (!form.checkValidity()) { form.reportValidity(); return; }
    const data = Object.fromEntries(new FormData(form));
    for (const k of ["monthlyIncome", "requestedAmount", "tenureMonths"]) data[k] = Number(data[k]);
    if (!data.email) delete data.email;
    const btn = $("submit");
    btn.disabled = true; btn.textContent = "Submitting…";
    try {
      const app = await api("/api/v1/applications", {
        method: "POST", body: JSON.stringify(data),
        headers: { "Idempotency-Key": crypto.randomUUID() },
      });
      msg.textContent = `Submitted ${app.reference}`; msg.className = "msg good";
      showJourney(app);
      freshNic();
      loadQueue();
    } catch (e) {
      msg.textContent = e.message;
    } finally {
      btn.disabled = false; btn.textContent = "Submit application";
    }
  }

  // ---------------------------------------------------------------- journey
  function stationStates(app) {
    const s = app.status;
    const reasons = app.decisionReasons || [];
    const passedKyc = (app.history || []).some((h) => h.to === "KYC_VERIFIED");
    const fromApproved = (app.history || []).some((h) => h.from === "APPROVED" && h.to === "MANUAL_REVIEW");
    const set = (done, at, atState) =>
      STATIONS.map((_, i) => (i < done ? "done" : i === at ? atState : "todo"));

    switch (s) {
      case "SUBMITTED": return set(1, 1, "wait");
      case "KYC_PENDING": return set(1, 1, "wait");
      case "KYC_FAILED": return set(1, 1, "stop");
      case "KYC_VERIFIED": return set(2, 2, "wait");
      case "REJECTED": return set(3, 3, "stop");
      case "APPROVED": return set(4, 4, "wait");
      case "DISBURSEMENT_PENDING": return set(4, 4, "wait");
      case "DISBURSED": return set(5, -1, "done");
      case "MANUAL_REVIEW":
        if (!passedKyc) return set(1, 1, "review");
        if (fromApproved) return set(4, 4, "review");
        if (reasons.includes("M04_BUREAU_UNAVAILABLE") || reasons.includes("M03_THIN_FILE")) return set(2, 2, "review");
        return set(3, 3, "review");
      default: return set(0, 0, "wait");
    }
  }

  function noteFor(app) {
    const reasons = (app.decisionReasons || []).map((r) => REASON[r] || r).join(", ");
    switch (app.status) {
      case "DISBURSED": return `Paid out to loan account ${app.loanAccount}.`;
      case "KYC_PENDING": return "The e-KYC provider did not answer after three tries. Reconciliation retries it; nothing else moves until identity is confirmed.";
      case "KYC_FAILED": return "The identity provider says the NIC, name and date of birth do not match. This application is closed.";
      case "REJECTED": return `Declined: ${reasons}.`;
      case "MANUAL_REVIEW": return `A person needs to decide: ${reasons || lastReason(app)}.`;
      case "DISBURSEMENT_PENDING": return "Core banking timed out after the request was sent, so the money may have moved. LendBridge will not re-send; reconciliation asks core banking by reference first.";
      case "APPROVED": return "Approved and ready for core banking.";
      default: return "";
    }
  }

  function lastReason(app) {
    const h = app.history || [];
    return h.length ? h[h.length - 1].reason : "";
  }

  function showJourney(app) {
    state.current = app.reference;
    $("journey-empty").hidden = true;
    $("journey").hidden = false;
    $("j-ref").textContent = app.reference;
    const pill = $("j-status");
    pill.textContent = LABEL[app.status] || app.status;
    pill.dataset.tone = TONE[app.status] || "";

    const line = $("line");
    line.replaceChildren();
    const states = stationStates(app);
    const progress = el("li", { className: "progress", "aria-hidden": "true" });
    line.append(progress);
    STATIONS.forEach((st, i) => {
      const mark = states[i] === "done" ? "✓" : states[i] === "stop" ? "✕" : states[i] === "review" ? "?" : "";
      const label = { done: "complete", wait: "in progress", stop: "stopped", review: "waiting for review", todo: "not reached" }[states[i]];
      line.append(el("li", { className: "station", dataset: { state: states[i] }, "aria-label": `${st.name}: ${label}` },
        el("span", { className: "dot", "aria-hidden": "true" }, mark),
        el("strong", {}, st.name), el("span", {}, st.detail)));
    });
    const lastDone = states.lastIndexOf("done");
    requestAnimationFrame(() => {
      progress.style.width = lastDone <= 0 ? "0" : `${(lastDone / (STATIONS.length - 1)) * 80}%`;
    });

    $("j-note").textContent = noteFor(app);

    const facts = $("facts");
    facts.replaceChildren();
    const fact = (k, v) => v != null && v !== "" && facts.append(el("div", {}, el("dt", {}, k), el("dd", {}, String(v))));
    fact("Applicant", `${app.applicant.name}  (${app.applicant.nic})`);
    fact("Amount", `LKR ${lkr.format(app.requestedAmount)}`);
    fact("Tenure", `${app.tenureMonths} months`);
    fact("Credit score", app.creditScore);
    fact("Loan account", app.loanAccount);

    const hist = $("history");
    hist.replaceChildren(...(app.history || []).map((h) =>
      el("li", {}, el("strong", {}, LABEL[h.to] || h.to), ` · ${h.reason || ""}`,
        el("time", { dateTime: h.at }, `${when.format(new Date(h.at))} by ${h.actor}`))));

    loadCalls(app.reference);
  }

  async function loadCalls(ref) {
    const body = $("calls");
    const hint = $("calls-hint");
    body.replaceChildren();
    hint.textContent = "";
    try {
      const calls = await api(`/api/v1/ops/integrations/${encodeURIComponent(ref)}`);
      const tone = (o) => (["OK", "FOUND"].includes(o) ? "ok" : ["REJECTED", "CLIENT_ERROR", "SOAP_FAULT_CLIENT"].includes(o) ? "stop" : "wait");
      body.replaceChildren(...calls.map((c) => el("tr", {},
        el("td", {}, { ekyc: "e-KYC", bureau: "Bureau (SOAP)", corebanking: "Core banking" }[c.provider] || c.provider),
        el("td", {}, c.operation),
        el("td", { dataset: { tone: tone(c.outcome) } }, `${c.outcome.replaceAll("_", " ").toLowerCase()}${c.httpStatus ? ` (${c.httpStatus})` : ""}`),
        el("td", { className: "num" }, String(c.latencyMs)))));
      if (!calls.length) hint.textContent = "No provider was called for this application.";
      else hint.textContent = "One row per attempt. Payloads are never stored.";
    } catch (e) {
      hint.textContent = e.status === 403 ? "Provider calls are visible to operations and admin roles." : e.message;
    }
  }

  async function openReference(ref) {
    try {
      showJourney(await api(`/api/v1/applications/${encodeURIComponent(ref.trim())}`));
    } catch (e) {
      $("journey-empty").hidden = false;
      $("journey").hidden = true;
      $("journey-empty").textContent = e.status === 404 ? `No application with reference ${ref}.` : e.message;
    }
  }

  // ---------------------------------------------------------------- queue
  async function loadQueue() {
    const body = $("queue");
    const msg = $("queue-msg");
    msg.textContent = "";
    try {
      const page = await api("/api/v1/ops/exceptions?size=50");
      if (!page.content.length) {
        body.replaceChildren(el("tr", {}, el("td", { className: "empty-row", colSpan: 7 },
          "Nothing is stuck. Try the “Core banking times out after paying” scenario to see reconciliation at work.")));
        return;
      }
      body.replaceChildren(...page.content.map((a) => {
        const actions = el("div", { className: "row-actions" });
        if (a.status === "MANUAL_REVIEW") {
          actions.append(el("button", { type: "button", onclick: () => openReview(a) }, "Review"));
        }
        return el("tr", {},
          el("td", {}, el("button", { type: "button", className: "ref", onclick: () => showJourney(a) }, a.reference)),
          el("td", {}, `${a.applicant.name} · ${a.applicant.nic}`),
          el("td", { className: "num" }, lkr.format(a.requestedAmount)),
          el("td", {}, el("span", { className: "pill", dataset: { tone: TONE[a.status] } }, LABEL[a.status])),
          el("td", {}, (a.decisionReasons || []).map((r) => REASON[r] || r).join(", ") || lastReason(a)),
          el("td", {}, when.format(new Date(a.updatedAt))),
          el("td", {}, actions));
      }));
    } catch (e) {
      body.replaceChildren(el("tr", {}, el("td", { className: "empty-row", colSpan: 7 },
        e.status === 403 ? "The exception queue is for operations and admin roles." : e.message)));
    }
  }

  async function reconcileNow() {
    const btn = $("reconcile");
    const msg = $("queue-msg");
    btn.disabled = true; btn.textContent = "Reconciling…";
    try {
      const r = await api("/api/v1/ops/reconcile", { method: "POST" });
      msg.className = "msg good";
      msg.textContent = r.examined === 0
        ? "Nothing needed reconciling."
        : `Checked ${r.examined}: ${r.disbursed} confirmed as paid, ${r.resent} safely re-sent, ${r.kycResolved} cleared e-KYC, ${r.escalated} sent to review, ${r.stillPending} still waiting.`;
      await loadQueue();
      if (state.current) openReference(state.current);
    } catch (e) {
      msg.className = "msg"; msg.textContent = e.message;
    } finally {
      btn.disabled = false; btn.textContent = "Reconcile now";
    }
  }

  // ---------------------------------------------------------------- review
  let reviewing = null;
  function openReview(app) {
    reviewing = app;
    $("review-ref").textContent = app.reference;
    $("review-why").textContent = noteFor(app);
    $("review-note").value = "";
    $("review").showModal();
  }

  async function submitReview(approve) {
    const note = $("review-note").value.trim();
    if (!note) { $("review-note").reportValidity(); return; }
    try {
      const app = await api(`/api/v1/ops/applications/${encodeURIComponent(reviewing.reference)}/review`, {
        method: "POST", body: JSON.stringify({ approve, note }),
      });
      $("review").close();
      showJourney(app);
      loadQueue();
    } catch (e) {
      $("review-why").textContent = e.status === 409 && approve
        ? "This loan cannot be approved: the applicant's identity was never verified."
        : e.message;
    }
  }

  // ---------------------------------------------------------------- wire up
  document.addEventListener("DOMContentLoaded", () => {
    $("scenario").addEventListener("change", freshNic);
    $("apply").addEventListener("submit", submitApplication);
    $("lookup").addEventListener("submit", (e) => { e.preventDefault(); const v = $("lookup-ref").value; if (v) openReference(v); });
    $("refresh").addEventListener("click", loadQueue);
    $("reconcile").addEventListener("click", reconcileNow);
    $("role").addEventListener("change", (e) => signIn(e.target.value));
    $("review-approve").addEventListener("click", (e) => { e.preventDefault(); submitReview(true); });
    $("review-reject").addEventListener("click", (e) => { e.preventDefault(); submitReview(false); });
    freshNic();
    signIn($("role").value);
  });
})();
