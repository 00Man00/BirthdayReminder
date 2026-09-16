"use client";

import { ChangeEvent, FormEvent, useCallback, useEffect, useMemo, useRef, useState } from "react";

type View = "overview" | "people" | "reminders" | "settings";
type CalendarType = "solar" | "lunar";

type Person = {
  id: string;
  name: string;
  relationship: string;
  calendarType: CalendarType;
  birthYear: number | null;
  month: number;
  day: number;
  isLeapMonth: boolean;
  leapMonthPolicy: string;
  shortMonthPolicy: string;
  feb29Policy: string;
  reminderDays: number[];
  notes: string;
  active: boolean;
  nextBirthday: string;
  daysUntil: number;
  birthdayDisplay: string;
  calendarLabel: string;
};

type UserSettings = {
  email: string;
  displayName: string;
  timezone: string;
  reminderHour: number;
  enabled: boolean;
};

type RuntimeReadiness = {
  emailDeliveryConfigured: boolean;
  reminderJobConfigured: boolean;
};

type PersonDraft = {
  name: string;
  relationship: string;
  calendarType: CalendarType;
  birthYear: string;
  month: number;
  day: number;
  isLeapMonth: boolean;
  leapMonthPolicy: string;
  shortMonthPolicy: string;
  feb29Policy: string;
  reminderDays: number[];
  notes: string;
  active: boolean;
};

const monthNames = ["正月", "二月", "三月", "四月", "五月", "六月", "七月", "八月", "九月", "十月", "冬月", "腊月"];
const lunarDayNames = ["初一", "初二", "初三", "初四", "初五", "初六", "初七", "初八", "初九", "初十", "十一", "十二", "十三", "十四", "十五", "十六", "十七", "十八", "十九", "二十", "廿一", "廿二", "廿三", "廿四", "廿五", "廿六", "廿七", "廿八", "廿九", "三十"];
const relationships = ["家人", "伴侣", "好朋友", "朋友", "同事", "同学", "客户", "其他"];
const reminderChoices = [30, 7, 3, 1, 0];

const emptyDraft = (): PersonDraft => ({
  name: "",
  relationship: "好朋友",
  calendarType: "solar",
  birthYear: "",
  month: 1,
  day: 1,
  isLeapMonth: false,
  leapMonthPolicy: "leap_if_exists_else_regular",
  shortMonthPolicy: "last_day",
  feb29Policy: "feb_28",
  reminderDays: [7, 0],
  notes: "",
  active: true,
});

async function requestJson<T>(url: string, init?: RequestInit): Promise<T> {
  let response: Response;
  try {
    response = await fetch(url, {
      ...init,
      credentials: "same-origin",
      headers: { "content-type": "application/json", ...(init?.headers ?? {}) },
    });
  } catch {
    throw new Error("网络连接中断，请检查网络后重试。");
  }
  const payload = (await response.json().catch(() => ({}))) as Record<string, unknown>;
  if (!response.ok) {
    const message = typeof payload?.error === "string" ? payload.error : "操作没有完成，请稍后再试";
    const error = new Error(message) as Error & { status?: number };
    error.status = response.status;
    if (response.status === 401 && typeof window !== "undefined") {
      window.dispatchEvent(new Event("niannian:session-expired"));
    }
    throw error;
  }
  return payload as T;
}

function normalizePerson(raw: Record<string, unknown>): Person {
  return {
    id: String(raw.id ?? ""),
    name: String(raw.name ?? ""),
    relationship: String(raw.relationship ?? "其他"),
    calendarType: (raw.calendarType ?? raw.calendar_type ?? "solar") as CalendarType,
    birthYear: raw.birthYear == null && raw.birth_year == null ? null : Number(raw.birthYear ?? raw.birth_year),
    month: Number(raw.month ?? 1),
    day: Number(raw.day ?? 1),
    isLeapMonth: Boolean(raw.isLeapMonth ?? raw.is_leap_month),
    leapMonthPolicy: String(raw.leapMonthPolicy ?? raw.leap_month_policy ?? "leap_if_exists_else_regular"),
    shortMonthPolicy: String(raw.shortMonthPolicy ?? raw.short_month_policy ?? "last_day"),
    feb29Policy: String(raw.feb29Policy ?? raw.feb29_policy ?? "feb_28"),
    reminderDays: Array.isArray(raw.reminderDays)
      ? raw.reminderDays.map(Number)
      : Array.isArray(raw.reminder_days)
        ? (raw.reminder_days as unknown[]).map(Number)
        : [0],
    notes: String(raw.notes ?? ""),
    active: raw.active !== false && raw.active !== 0,
    nextBirthday: String(raw.nextBirthday ?? raw.next_birthday ?? ""),
    daysUntil: Number(raw.daysUntil ?? raw.days_until ?? 0),
    birthdayDisplay: String(raw.birthdayDisplay ?? raw.birthday_display ?? ""),
    calendarLabel: String(raw.calendarLabel ?? raw.calendar_label ?? ((raw.calendarType ?? raw.calendar_type) === "lunar" ? "农历" : "公历")),
  };
}

function toneFor(value: string) {
  const tones = ["coral", "plum", "sage", "gold"];
  return tones[[...value].reduce((sum, char) => sum + char.charCodeAt(0), 0) % tones.length];
}

function dateParts(iso: string) {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(iso);
  return match ? { month: Number(match[2]), day: Number(match[3]) } : { month: 0, day: 0 };
}

function daysText(days: number) {
  if (days === 0) return "就是今天";
  if (days === 1) return "就在明天";
  return `还有 ${days} 天`;
}

function reminderText(days: number[]) {
  return [...days]
    .sort((a, b) => b - a)
    .map((day) => day === 0 ? "生日当天" : `提前 ${day} 天`)
    .join("、");
}

function greeting() {
  const hour = new Date().getHours();
  if (hour < 6) return "夜深了";
  if (hour < 12) return "早上好";
  if (hour < 18) return "下午好";
  return "晚上好";
}

export function BirthdayApp() {
  const [view, setView] = useState<View>("overview");
  const [people, setPeople] = useState<Person[]>([]);
  const [settings, setSettings] = useState<UserSettings | null>(null);
  const [accountPhoneLast4, setAccountPhoneLast4] = useState("");
  const [runtime, setRuntime] = useState<RuntimeReadiness>({
    emailDeliveryConfigured: false,
    reminderJobConfigured: false,
  });
  const [loading, setLoading] = useState(true);
  const [authenticated, setAuthenticated] = useState(true);
  const [error, setError] = useState("");
  const [toast, setToast] = useState("");
  const [modalOpen, setModalOpen] = useState(false);
  const [editingId, setEditingId] = useState<string | null>(null);
  const [draft, setDraft] = useState<PersonDraft>(emptyDraft);
  const [saving, setSaving] = useState(false);
  const [query, setQuery] = useState("");
  const [relationshipFilter, setRelationshipFilter] = useState("全部关系");
  const [confirmDelete, setConfirmDelete] = useState<Person | null>(null);
  const [testingEmail, setTestingEmail] = useState(false);
  const importInput = useRef<HTMLInputElement>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const session = await requestJson<{
        authenticated?: boolean;
        user?: { phoneLast4?: string };
        settings?: Partial<UserSettings>;
        runtime?: Partial<RuntimeReadiness>;
      }>("/api/session");
      if (session.authenticated === false) {
        setAuthenticated(false);
        return;
      }
      const source = session.settings ?? {};
      setAccountPhoneLast4(String(session.user?.phoneLast4 ?? ""));
      setSettings({
        email: String(source.email ?? ""),
        displayName: String(source.displayName ?? source.email ?? "你"),
        timezone: String(source.timezone ?? "Asia/Shanghai"),
        reminderHour: Number(source.reminderHour ?? 9),
        enabled: source.enabled !== false,
      });
      setRuntime({
        emailDeliveryConfigured:
          session.runtime?.emailDeliveryConfigured === true,
        reminderJobConfigured: session.runtime?.reminderJobConfigured === true,
      });
      const data = await requestJson<{ people?: Record<string, unknown>[] }>("/api/people");
      setPeople((data.people ?? []).map(normalizePerson).sort((a, b) => a.daysUntil - b.daysUntil));
      setAuthenticated(true);
    } catch (caught) {
      const status = (caught as Error & { status?: number }).status;
      if (status === 401) setAuthenticated(false);
      else setError(caught instanceof Error ? caught.message : "暂时无法读取数据");
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    const timer = window.setTimeout(() => void load(), 0);
    return () => window.clearTimeout(timer);
  }, [load]);
  useEffect(() => {
    const expired = () => {
      setAuthenticated(false);
      setPeople([]);
      setSettings(null);
    };
    window.addEventListener("niannian:session-expired", expired);
    return () => window.removeEventListener("niannian:session-expired", expired);
  }, []);
  useEffect(() => {
    if (!toast) return;
    const timer = window.setTimeout(() => setToast(""), 3200);
    return () => window.clearTimeout(timer);
  }, [toast]);
  useEffect(() => {
    if (!modalOpen && !confirmDelete) return;
    const close = (event: KeyboardEvent) => {
      if (event.key === "Escape") { setModalOpen(false); setConfirmDelete(null); }
    };
    window.addEventListener("keydown", close);
    return () => window.removeEventListener("keydown", close);
  }, [modalOpen, confirmDelete]);

  const upcoming = useMemo(() => people.filter((person) => person.active).sort((a, b) => a.daysUntil - b.daysUntil), [people]);
  const next = upcoming[0] ?? null;
  const withinThirtyDays = upcoming.filter((person) => person.daysUntil <= 30).length;
  const filteredPeople = useMemo(() => people.filter((person) => {
    const matchesText = `${person.name} ${person.relationship}`.toLowerCase().includes(query.trim().toLowerCase());
    const matchesRelation = relationshipFilter === "全部关系" || person.relationship === relationshipFilter;
    return matchesText && matchesRelation;
  }), [people, query, relationshipFilter]);

  const openAdd = () => {
    setEditingId(null);
    setDraft(emptyDraft());
    setModalOpen(true);
  };

  const openEdit = (person: Person) => {
    setEditingId(person.id);
    setDraft({
      name: person.name,
      relationship: person.relationship,
      calendarType: person.calendarType,
      birthYear: person.birthYear?.toString() ?? "",
      month: person.month,
      day: person.day,
      isLeapMonth: person.isLeapMonth,
      leapMonthPolicy: person.leapMonthPolicy,
      shortMonthPolicy: person.shortMonthPolicy,
      feb29Policy: person.feb29Policy,
      reminderDays: [...person.reminderDays],
      notes: person.notes,
      active: person.active,
    });
    setModalOpen(true);
  };

  const submitPerson = async (event: FormEvent) => {
    event.preventDefault();
    if (!draft.name.trim()) { setToast("请填写名字"); return; }
    setSaving(true);
    try {
      const maximumDay = draft.calendarType === "lunar"
        ? 30
        : new Date(draft.birthYear ? Number(draft.birthYear) : 2024, draft.month, 0).getDate();
      const body = JSON.stringify({
        ...draft,
        name: draft.name.trim(),
        birthYear: draft.birthYear ? Number(draft.birthYear) : null,
        day: Math.min(draft.day, maximumDay),
        reminderDays: [...new Set(draft.reminderDays)].sort((a, b) => b - a),
      });
      await requestJson(editingId ? `/api/people/${editingId}` : "/api/people", { method: editingId ? "PUT" : "POST", body });
      setModalOpen(false);
      setToast(editingId ? "资料已更新" : "已经记下这个重要的人");
      await load();
    } catch (caught) {
      setToast(caught instanceof Error ? caught.message : "保存失败");
    } finally {
      setSaving(false);
    }
  };

  const deletePerson = async () => {
    if (!confirmDelete) return;
    setSaving(true);
    try {
      await requestJson(`/api/people/${confirmDelete.id}`, { method: "DELETE" });
      setConfirmDelete(null);
      setToast("已删除，未来提醒也已停止");
      await load();
    } catch (caught) {
      setToast(caught instanceof Error ? caught.message : "删除失败");
    } finally { setSaving(false); }
  };

  const saveSettings = async (event: FormEvent) => {
    event.preventDefault();
    if (!settings) return;
    setSaving(true);
    try {
      await requestJson("/api/settings", { method: "PUT", body: JSON.stringify(settings) });
      setToast("提醒设置已保存");
      await load();
    } catch (caught) { setToast(caught instanceof Error ? caught.message : "保存失败"); }
    finally { setSaving(false); }
  };

  const testEmail = async () => {
    setTestingEmail(true);
    try {
      await requestJson("/api/test-email", { method: "POST", body: "{}" });
      setToast("测试邮件已发送，请检查收件箱");
    } catch (caught) { setToast(caught instanceof Error ? caught.message : "测试邮件发送失败"); }
    finally { setTestingEmail(false); }
  };

  const logout = async () => {
    try {
      await requestJson("/api/auth/logout", { method: "POST", body: "{}" });
      setPeople([]);
      setSettings(null);
      setAuthenticated(false);
    } catch (caught) {
      setToast(caught instanceof Error ? caught.message : "退出登录失败");
    }
  };

  const importBackup = async (event: ChangeEvent<HTMLInputElement>) => {
    const file = event.target.files?.[0];
    event.target.value = "";
    if (!file) return;
    if (file.size > 2 * 1024 * 1024) {
      setToast("备份文件超过 2 MB，请检查内容后再导入");
      return;
    }
    try {
      const parsed = JSON.parse(await file.text());
      const result = await requestJson<{ imported?: number }>("/api/import", { method: "POST", body: JSON.stringify(parsed) });
      setToast(`已导入 ${result.imported ?? 0} 位联系人`);
      await load();
    } catch (caught) { setToast(caught instanceof Error ? caught.message : "导入文件无效"); }
  };

  if (loading) return <LoadingScreen />;
  if (!authenticated) return <SignInScreen onSignedIn={() => void load()} />;
  if (error && !settings) return <UnavailableScreen message={error} onRetry={() => void load()} />;

  const name = settings?.displayName?.split(/[\s@]/)[0] || "你";
  const reminderStatus = getReminderStatus(settings, runtime);

  return (
    <main className="app-shell">
      <aside className="sidebar">
        <button className="brand" type="button" onClick={() => setView("overview")} aria-label="回到概览">
          <span className="brand-mark">念</span><span>念念</span>
        </button>
        <nav aria-label="主导航">
          <NavButton active={view === "overview"} icon="⌂" label="概览" onClick={() => setView("overview")} />
          <NavButton active={view === "people"} icon="♧" label="重要的人" onClick={() => setView("people")} />
          <NavButton active={view === "reminders"} icon="◷" label="提醒计划" onClick={() => setView("reminders")} />
          <NavButton active={view === "settings"} icon="⚙" label="设置" onClick={() => setView("settings")} />
        </nav>
        <div className="sidebar-note"><span>✦</span><p>今天也别忘了<br />关心重要的人</p></div>
        <button className="profile" type="button" onClick={() => setView("settings")} aria-label="打开账号设置">
          <span className="avatar">{name.slice(0, 1).toUpperCase()}</span>
          <span><strong>{name}</strong><small>手机号尾号 {accountPhoneLast4}</small></span><b>···</b>
        </button>
      </aside>

      <section className="content">
        {error && <div className="error-banner" role="alert"><span>!</span><p>{error}</p><button type="button" onClick={() => void load()}>重试</button></div>}
        {view === "overview" && (
          <>
            <PageHeader eyebrow={formatToday()} title={`${greeting()}，${name}`} subtitle={people.length ? `接下来 30 天有 ${withinThirtyDays} 个值得期待的日子。` : "从记下第一个重要的人开始吧。"} onAdd={openAdd} />
            {next ? <NextBirthday person={next} onEdit={() => openEdit(next)} /> : <EmptyHero onAdd={openAdd} />}
            <section className="section-block">
              <SectionHeading eyebrow="UP NEXT" title="即将到来的生日" action={people.length ? "管理全部" : undefined} onAction={() => setView("people")} />
              {upcoming.length ? (
                <div className="birthday-grid">
                  {upcoming.slice(0, 6).map((person) => <BirthdayCard person={person} key={person.id} onClick={() => openEdit(person)} />)}
                </div>
              ) : <EmptyInline text="还没有生日计划，添加后就会在这里按日期排列。" onAdd={openAdd} />}
            </section>
            <section className="reminder-strip">
              <span className="mail-icon">✉</span>
              <div><strong>{reminderStatus.title}</strong><p>{reminderStatus.detail}</p></div>
              <button type="button" className="status" onClick={() => setView("settings")}><i className={reminderStatus.ready ? "on" : "off"}></i>{reminderStatus.label}</button>
            </section>
          </>
        )}

        {view === "people" && (
          <>
            <PageHeader eyebrow="PEOPLE" title="重要的人" subtitle={`已经替你记住 ${people.length} 个人的生日。`} onAdd={openAdd} />
            <div className="toolbar">
              <label className="search-box"><span>⌕</span><input value={query} onChange={(event) => setQuery(event.target.value)} placeholder="搜索名字或关系" aria-label="搜索联系人" /></label>
              <select value={relationshipFilter} onChange={(event) => setRelationshipFilter(event.target.value)} aria-label="按关系筛选">
                <option>全部关系</option>{relationships.map((value) => <option key={value}>{value}</option>)}
              </select>
            </div>
            {filteredPeople.length ? (
              <div className="people-list">
                {filteredPeople.map((person) => <PersonRow person={person} key={person.id} onEdit={() => openEdit(person)} onDelete={() => setConfirmDelete(person)} />)}
              </div>
            ) : <EmptyInline text={people.length ? "没有找到符合条件的人。" : "这里还空着，添加第一个重要的人吧。"} onAdd={people.length ? undefined : openAdd} />}
          </>
        )}

        {view === "reminders" && (
          <>
            <PageHeader eyebrow="REMINDERS" title="提醒计划" subtitle="每次生日可以有多次提醒，提前准备和当天祝福互不影响。" onAdd={openAdd} />
            <div className="timeline-panel">
              <div className="timeline-head"><span>未来生日</span><span>邮件计划</span></div>
              {upcoming.length ? upcoming.map((person) => (
                <article className="timeline-row" key={person.id}>
                  <div className={`timeline-dot ${toneFor(person.name)}`}>{dateParts(person.nextBirthday).day}</div>
                  <div className="timeline-person"><strong>{person.name}</strong><span>{person.nextBirthday} · {person.birthdayDisplay || person.calendarLabel}</span></div>
                  <div className="rule-chips">{[...person.reminderDays].sort((a, b) => b - a).map((day) => <span key={day}>{day === 0 ? "当天祝福" : `提前 ${day} 天`}</span>)}</div>
                  <button type="button" onClick={() => openEdit(person)}>调整</button>
                </article>
              )) : <EmptyInline text="添加联系人后，提醒时间线会自动生成。" onAdd={openAdd} />}
            </div>
            <div className="info-card"><span>◎</span><div><strong>下一次生日会自动更新</strong><p>念念每次都会从原始公历或农历规则重新计算，不会因为发送了提前提醒而漏掉生日当天，也无需你每年修改日期。</p></div></div>
          </>
        )}

        {view === "settings" && settings && (
          <>
            <PageHeader eyebrow="SETTINGS" title="提醒与账号" subtitle="你的资料按账号独立保存，换一台设备登录也能继续使用。" />
            <form className="settings-grid" onSubmit={saveSettings}>
              <section className="settings-card">
                <div className="settings-card-head"><span>✉</span><div><h2>邮件提醒</h2><p>发送到你设置的接收邮箱</p></div></div>
                <div className={`readiness-note ${reminderStatus.ready ? "ready" : "pending"}`} role="status">
                  <span>{reminderStatus.ready ? "✓" : "!"}</span>
                  <div><strong>{reminderStatus.title}</strong><p>{reminderStatus.detail}</p></div>
                </div>
                <label className="field"><span>接收邮箱</span><input type="email" required maxLength={254} autoComplete="email" value={settings.email} onChange={(event) => setSettings({ ...settings, email: event.target.value })} /><small>用于接收生日邮件，和登录手机号分别保存。</small></label>
                <div className="field-row">
                  <label className="field"><span>所在时区</span><select value={settings.timezone} onChange={(event) => setSettings({ ...settings, timezone: event.target.value })}><option value="Asia/Shanghai">中国标准时间</option><option value="Asia/Hong_Kong">香港时间</option><option value="Asia/Taipei">台北时间</option><option value="Asia/Singapore">新加坡时间</option><option value="America/Los_Angeles">美国太平洋时间</option><option value="America/New_York">美国东部时间</option><option value="Europe/London">伦敦时间</option></select></label>
                  <label className="field"><span>开始提醒的时间</span><select value={settings.reminderHour} onChange={(event) => setSettings({ ...settings, reminderHour: Number(event.target.value) })}>{Array.from({ length: 24 }, (_, hour) => <option value={hour} key={hour}>{String(hour).padStart(2, "0")}:00</option>)}</select><small>这是最早发送时间；定时检查和邮件投递可能稍晚。</small></label>
                </div>
                <label className="switch-row" htmlFor="settings-enabled"><span className="visually-hidden">自动提醒</span><span><strong>自动提醒</strong><small>关闭后不会发送任何生日邮件</small></span><input id="settings-enabled" type="checkbox" checked={settings.enabled} onChange={(event) => setSettings({ ...settings, enabled: event.target.checked })} /></label>
                <div className="settings-actions"><button type="button" className="secondary-button" onClick={() => void testEmail()} disabled={testingEmail || !runtime.emailDeliveryConfigured} title={runtime.emailDeliveryConfigured ? undefined : "邮件服务配置完成后才可发送测试邮件"}>{testingEmail ? "正在发送…" : "发送测试邮件"}</button><button className="primary-button" disabled={saving}>{saving ? "保存中…" : "保存设置"}</button></div>
              </section>

              <section className="settings-card">
                <div className="settings-card-head"><span>⇄</span><div><h2>备份与迁移</h2><p>随时把资料带到另一台设备或新部署</p></div></div>
                <div className="transfer-box"><div><strong>导出完整备份</strong><p>包含联系人、生日规则和提醒设置，不包含账号密钥。</p></div><a className="secondary-button" href="/api/export" download>导出 JSON</a></div>
                <div className="transfer-box"><div><strong>从备份导入</strong><p>导入的人会安全归属到当前登录账号。</p></div><button type="button" className="secondary-button" onClick={() => importInput.current?.click()}>选择文件</button><input ref={importInput} className="visually-hidden" type="file" accept="application/json,.json" onChange={importBackup} /></div>
                <div className="privacy-note"><span>♢</span><p>每个账号只能读取自己的联系人。导出文件含有生日资料，请像通讯录一样妥善保管。</p></div>
              </section>

              <section className="settings-card account-card">
                <div className={`large-avatar ${toneFor(name)}`}>{name.slice(0, 1).toUpperCase()}</div><div><h2>{settings.displayName}</h2><p>手机号尾号 {accountPhoneLast4}</p><span>通过短信验证码登录</span></div><button className="text-button" type="button" onClick={() => void logout()}>退出登录</button>
              </section>
            </form>
          </>
        )}
      </section>

      {modalOpen && <PersonModal draft={draft} setDraft={setDraft} editing={Boolean(editingId)} saving={saving} onClose={() => setModalOpen(false)} onSubmit={submitPerson} />}
      {confirmDelete && <ConfirmDialog person={confirmDelete} busy={saving} onCancel={() => setConfirmDelete(null)} onConfirm={() => void deletePerson()} />}
      {toast && <div className="toast" role="status"><span>✓</span>{toast}</div>}
    </main>
  );
}

function getReminderStatus(
  settings: UserSettings | null,
  runtime: RuntimeReadiness,
): { ready: boolean; title: string; detail: string; label: string } {
  if (!settings?.enabled) {
    return {
      ready: false,
      title: "自动邮件提醒目前已暂停",
      detail: "联系人和提醒规则仍会保留，重新开启后才会发送生日邮件。",
      label: "去开启",
    };
  }
  if (!runtime.emailDeliveryConfigured) {
    return {
      ready: false,
      title: "邮件服务尚未接通",
      detail: "生日资料会正常保存；完成邮件服务配置后才会真正发信。",
      label: "待配置",
    };
  }
  if (!runtime.reminderJobConfigured) {
    return {
      ready: false,
      title: "自动检查尚未完成安全配置",
      detail: "邮件服务已就绪，还需要配置受保护的定时检查入口。",
      label: "待配置",
    };
  }
  return {
    ready: true,
    title: "自动邮件提醒已准备就绪",
    detail: "站点会在安全的定时任务触发后，按你设置的日期和时间检查提醒。",
    label: `每天 ${String(settings.reminderHour).padStart(2, "0")}:00 后`,
  };
}

function NavButton({ active, icon, label, onClick }: { active: boolean; icon: string; label: string; onClick: () => void }) {
  return <button className={`nav-item ${active ? "active" : ""}`} type="button" onClick={onClick}><span>{icon}</span><b>{label}</b></button>;
}

function PageHeader({ eyebrow, title, subtitle, onAdd }: { eyebrow: string; title: string; subtitle: string; onAdd?: () => void }) {
  return <header className="topbar"><div><p className="eyebrow">{eyebrow}</p><h1>{title} <span aria-hidden="true">✦</span></h1><p>{subtitle}</p></div>{onAdd && <button className="primary-button" type="button" onClick={onAdd}><span>＋</span> 添加重要的人</button>}</header>;
}

function SectionHeading({ eyebrow, title, action, onAction }: { eyebrow: string; title: string; action?: string; onAction?: () => void }) {
  return <div className="section-heading"><div><span className="kicker">{eyebrow}</span><h2>{title}</h2></div>{action && <button type="button" onClick={onAction}>{action} <span>→</span></button>}</div>;
}

function NextBirthday({ person, onEdit }: { person: Person; onEdit: () => void }) {
  return <section className="hero-card" aria-labelledby="next-title"><div className="hero-copy"><span className="pill">下一次生日</span><p className="countdown">{person.daysUntil === 0 ? "就是" : "还有"} <strong>{person.daysUntil}</strong> {person.daysUntil === 0 ? "今天" : "天"}</p><h2 id="next-title">{person.name}的生日</h2><p>{person.nextBirthday} · {person.relationship} · {person.birthdayDisplay || person.calendarLabel}</p><div className="hero-actions"><button type="button" onClick={onEdit}>查看详情</button><span>邮件提醒 · {reminderText(person.reminderDays)}</span></div></div><CakeArt /></section>;
}

function CakeArt() {
  return <div className="cake-art" aria-hidden="true"><i className="spark one">✦</i><i className="spark two">·</i><div className="candle"><span></span></div><div className="cake-top">♡</div><div className="cake-base"><span>HAPPY DAY</span></div></div>;
}

function EmptyHero({ onAdd }: { onAdd: () => void }) {
  return <section className="empty-hero"><div><span className="pill">从这里开始</span><h2>把重要的日子，交给念念</h2><p>添加名字、关系和生日。以后无论是否打开工具，我们都会按计划提醒你。</p><button type="button" onClick={onAdd}>＋ 添加第一个人</button></div><div className="empty-circles" aria-hidden="true"><i>♡</i><span></span><b></b></div></section>;
}

function BirthdayCard({ person, onClick }: { person: Person; onClick: () => void }) {
  const parts = dateParts(person.nextBirthday); const tone = toneFor(person.name);
  return <button className="birthday-card" type="button" onClick={onClick}><span className={`date-badge ${tone}`}><strong>{String(parts.day).padStart(2, "0")}</strong><small>{parts.month} 月</small></span><span className={`mini-avatar ${tone}`}>{person.name.slice(0, 1)}</span><span className="person-copy"><strong>{person.name}</strong><small>{person.relationship} · {person.calendarLabel}</small></span><span className="days-left">{daysText(person.daysUntil)}</span></button>;
}

function PersonRow({ person, onEdit, onDelete }: { person: Person; onEdit: () => void; onDelete: () => void }) {
  const parts = dateParts(person.nextBirthday); const tone = toneFor(person.name);
  return <article className={`person-row ${person.active ? "" : "paused"}`}><div className={`large-avatar ${tone}`}>{person.name.slice(0, 1)}</div><div className="row-identity"><strong>{person.name}</strong><span>{person.relationship}</span></div><div className="row-birthday"><strong>{person.birthdayDisplay || `${person.month} 月 ${person.day} 日`}</strong><span>{person.calendarLabel}{person.isLeapMonth ? " · 闰月" : ""}</span></div><div className="row-next"><strong>{parts.month} 月 {parts.day} 日</strong><span>{person.active ? daysText(person.daysUntil) : "提醒已暂停"}</span></div><div className="row-reminders"><strong>{person.reminderDays.length} 次提醒</strong><span>{reminderText(person.reminderDays)}</span></div><div className="row-actions"><button type="button" onClick={onEdit}>编辑</button><button type="button" className="danger-text" onClick={onDelete}>删除</button></div></article>;
}

function EmptyInline({ text, onAdd }: { text: string; onAdd?: () => void }) {
  return <div className="empty-inline"><span>♡</span><p>{text}</p>{onAdd && <button type="button" onClick={onAdd}>添加重要的人</button>}</div>;
}

function PersonModal({ draft, setDraft, editing, saving, onClose, onSubmit }: { draft: PersonDraft; setDraft: (value: PersonDraft) => void; editing: boolean; saving: boolean; onClose: () => void; onSubmit: (event: FormEvent) => void }) {
  const maxDay = draft.calendarType === "lunar"
    ? 30
    : new Date(draft.birthYear ? Number(draft.birthYear) : 2024, draft.month, 0).getDate();
  const safeDay = Math.min(draft.day, maxDay);
  const normalizedDraft = safeDay === draft.day ? draft : { ...draft, day: safeDay };
  const updateDraft = (values: Partial<PersonDraft>) => setDraft({ ...normalizedDraft, ...values });
  const updateRelation = (relationship: string) => updateDraft({
    relationship,
    reminderDays: ["家人", "伴侣", "好朋友"].includes(relationship) ? [7, 0] : [0],
  });
  const toggleReminder = (value: number) => updateDraft({
    reminderDays: normalizedDraft.reminderDays.includes(value)
      ? normalizedDraft.reminderDays.filter((day) => day !== value)
      : [...normalizedDraft.reminderDays, value],
  });

  return (
    <div
      className="modal-backdrop"
      role="presentation"
      onMouseDown={(event) => {
        if (event.target === event.currentTarget) onClose();
      }}
    >
      <section className="modal" role="dialog" aria-modal="true" aria-labelledby="person-modal-title">
        <header>
          <div>
            <p>{editing ? "EDIT PERSON" : "NEW PERSON"}</p>
            <h2 id="person-modal-title">{editing ? "编辑生日资料" : "记下重要的人"}</h2>
          </div>
          <button type="button" onClick={onClose} aria-label="关闭">×</button>
        </header>

        <form onSubmit={onSubmit}>
          <div className="form-scroll">
            <div className="field-row">
              <label className="field" htmlFor="person-name">
                <span>名字 *</span>
                <input
                  id="person-name"
                  maxLength={60}
                  value={normalizedDraft.name}
                  onChange={(event) => updateDraft({ name: event.target.value })}
                  placeholder="例如：林小满"
                  required
                />
              </label>
              <label className="field" htmlFor="person-relationship">
                <span>关系</span>
                <select
                  id="person-relationship"
                  value={normalizedDraft.relationship}
                  onChange={(event) => updateRelation(event.target.value)}
                >
                  {relationships.map((value) => <option key={value}>{value}</option>)}
                </select>
              </label>
            </div>

            <div className="field">
              <span>生日使用</span>
              <div className="segmented" role="group" aria-label="生日历法">
                <button
                  type="button"
                  className={normalizedDraft.calendarType === "solar" ? "selected" : ""}
                  aria-pressed={normalizedDraft.calendarType === "solar"}
                  onClick={() => updateDraft({ calendarType: "solar", isLeapMonth: false })}
                >
                  公历 / 新历
                </button>
                <button
                  type="button"
                  className={normalizedDraft.calendarType === "lunar" ? "selected" : ""}
                  aria-pressed={normalizedDraft.calendarType === "lunar"}
                  onClick={() => updateDraft({ calendarType: "lunar" })}
                >
                  农历
                </button>
              </div>
            </div>

            <div className="date-fields">
              <label className="field year-field" htmlFor="person-birth-year">
                <span>出生年份 <small>可不填</small></span>
                <input
                  id="person-birth-year"
                  type="number"
                  min="1900"
                  max="2100"
                  value={normalizedDraft.birthYear}
                  onChange={(event) => updateDraft({ birthYear: event.target.value })}
                  placeholder="例如 1996"
                />
              </label>
              <label className="field" htmlFor="person-birth-month">
                <span>{normalizedDraft.calendarType === "lunar" ? "农历月份" : "月份"}</span>
                <select
                  id="person-birth-month"
                  value={normalizedDraft.month}
                  onChange={(event) => updateDraft({ month: Number(event.target.value) })}
                >
                  {Array.from({ length: 12 }, (_, index) => (
                    <option value={index + 1} key={index}>
                      {normalizedDraft.calendarType === "lunar" ? monthNames[index] : `${index + 1} 月`}
                    </option>
                  ))}
                </select>
              </label>
              <label className="field" htmlFor="person-birth-day">
                <span>{normalizedDraft.calendarType === "lunar" ? "农历日期" : "日期"}</span>
                <select
                  id="person-birth-day"
                  value={safeDay}
                  onChange={(event) => updateDraft({ day: Number(event.target.value) })}
                >
                  {Array.from({ length: maxDay }, (_, index) => (
                    <option value={index + 1} key={index}>
                      {normalizedDraft.calendarType === "lunar" ? lunarDayNames[index] : `${index + 1} 日`}
                    </option>
                  ))}
                </select>
              </label>
            </div>

            {normalizedDraft.calendarType === "lunar" && (
              <div className="advanced-box">
                <label className="check-row" htmlFor="person-leap-month">
                  <span className="visually-hidden">出生在闰月</span>
                  <input
                    id="person-leap-month"
                    type="checkbox"
                    checked={normalizedDraft.isLeapMonth}
                    onChange={(event) => updateDraft({ isLeapMonth: event.target.checked })}
                  />
                  <span><strong>出生在闰月</strong><small>例如“闰四月”，请勾选并选择四月</small></span>
                </label>
                {normalizedDraft.isLeapMonth && (
                  <label className="field" htmlFor="person-leap-policy">
                    <span>没有同名闰月的年份</span>
                    <select
                      id="person-leap-policy"
                      value={normalizedDraft.leapMonthPolicy}
                      onChange={(event) => updateDraft({ leapMonthPolicy: event.target.value })}
                    >
                      <option value="leap_if_exists_else_regular">改在普通同月过（推荐）</option>
                      <option value="regular_every_year">每年都在普通同月过</option>
                      <option value="same_leap_month_only">只在出现同名闰月时过</option>
                    </select>
                  </label>
                )}
                <label className="field" htmlFor="person-short-month-policy">
                  <span>农历三十遇到小月</span>
                  <select
                    id="person-short-month-policy"
                    value={normalizedDraft.shortMonthPolicy}
                    onChange={(event) => updateDraft({ shortMonthPolicy: event.target.value })}
                  >
                    <option value="last_day">改在本月最后一天（推荐）</option>
                    <option value="next_month_first">改在下月初一</option>
                    <option value="skip_year">当年不提醒</option>
                  </select>
                </label>
              </div>
            )}

            {normalizedDraft.calendarType === "solar" && normalizedDraft.month === 2 && safeDay === 29 && (
              <label className="field advanced-box" htmlFor="person-feb29-policy">
                <span>平年的 2 月 29 日生日</span>
                <select
                  id="person-feb29-policy"
                  value={normalizedDraft.feb29Policy}
                  onChange={(event) => updateDraft({ feb29Policy: event.target.value })}
                >
                  <option value="feb_28">2 月 28 日提醒（推荐）</option>
                  <option value="mar_01">3 月 1 日提醒</option>
                  <option value="leap_years_only">只在闰年提醒</option>
                </select>
              </label>
            )}

            <fieldset className="reminder-picker">
              <legend>什么时候提醒我</legend>
              <p>亲近关系默认提前一周和当天提醒，可以自由调整。</p>
              <div>
                {reminderChoices.map((value) => {
                  const inputId = `person-reminder-${value}`;
                  const selected = normalizedDraft.reminderDays.includes(value);
                  return (
                    <label className={selected ? "checked" : ""} htmlFor={inputId} key={value}>
                      <input id={inputId} type="checkbox" checked={selected} onChange={() => toggleReminder(value)} />
                      <strong>{value === 0 ? "当天" : `${value} 天前`}</strong>
                      <small>{value === 0 ? "送上祝福" : value === 7 ? "准备礼物" : "提前留意"}</small>
                    </label>
                  );
                })}
              </div>
              {normalizedDraft.reminderDays.length === 0 && <span className="validation-note">请至少选择一次提醒</span>}
            </fieldset>

            <label className="field" htmlFor="person-notes">
              <span>备注 <small>可不填</small></span>
              <textarea
                id="person-notes"
                maxLength={500}
                rows={3}
                value={normalizedDraft.notes}
                onChange={(event) => updateDraft({ notes: event.target.value })}
                placeholder="礼物灵感、喜好或其他想记住的事…"
              />
            </label>
            <label className="switch-row" htmlFor="person-active">
              <span className="visually-hidden">启用这个人的提醒</span>
              <span><strong>启用这个人的提醒</strong><small>关闭后保留资料，但不会发送邮件</small></span>
              <input
                id="person-active"
                type="checkbox"
                checked={normalizedDraft.active}
                onChange={(event) => updateDraft({ active: event.target.checked })}
              />
            </label>
          </div>

          <footer>
            <button type="button" className="secondary-button" onClick={onClose}>取消</button>
            <button type="submit" className="primary-button" disabled={saving || normalizedDraft.reminderDays.length === 0}>
              {saving ? "保存中…" : editing ? "保存修改" : "记下来"}
            </button>
          </footer>
        </form>
      </section>
    </div>
  );
}

function ConfirmDialog({ person, busy, onCancel, onConfirm }: { person: Person; busy: boolean; onCancel: () => void; onConfirm: () => void }) {
  return <div className="modal-backdrop"><section className="confirm-dialog" role="alertdialog" aria-modal="true" aria-labelledby="delete-title"><span className="warning-icon">!</span><h2 id="delete-title">删除 {person.name}？</h2><p>生日资料和未来提醒都会被删除。这个操作无法撤销。</p><div><button className="secondary-button" type="button" onClick={onCancel}>取消</button><button className="danger-button" type="button" onClick={onConfirm} disabled={busy}>{busy ? "删除中…" : "确认删除"}</button></div></section></div>;
}

function LoadingScreen() {
  return <main className="loading-screen"><div className="loading-mark">念</div><p>正在翻开重要的日子…</p><span></span></main>;
}

function UnavailableScreen({ message, onRetry }: { message: string; onRetry: () => void }) {
  return <main className="loading-screen" role="alert"><div className="loading-mark">念</div><p>{message}</p><button className="secondary-button" type="button" onClick={onRetry}>重新连接</button></main>;
}

function SignInScreen({ onSignedIn }: { onSignedIn: () => void }) {
  const [phone, setPhone] = useState("");
  const [code, setCode] = useState("");
  const [step, setStep] = useState<"phone" | "code">("phone");
  const [remaining, setRemaining] = useState(0);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState("");

  useEffect(() => {
    if (remaining <= 0) return;
    const timer = window.setTimeout(() => setRemaining(remaining - 1), 1000);
    return () => window.clearTimeout(timer);
  }, [remaining]);

  const sendCode = async (event?: FormEvent) => {
    event?.preventDefault();
    setBusy(true);
    setMessage("");
    try {
      await requestJson("/api/auth/request-code", {
        method: "POST",
        body: JSON.stringify({ phone }),
      });
      setStep("code");
      setRemaining(60);
      setMessage("如果手机号已获授权，验证码会在几分钟内送达。");
    } catch (caught) {
      setMessage(caught instanceof Error ? caught.message : "验证码发送失败，请检查网络后重试。");
    } finally {
      setBusy(false);
    }
  };

  const submitCode = async (event: FormEvent) => {
    event.preventDefault();
    setBusy(true);
    setMessage("");
    try {
      await requestJson("/api/auth/verify-code", {
        method: "POST",
        body: JSON.stringify({ phone, code }),
      });
      onSignedIn();
    } catch (caught) {
      setMessage(caught instanceof Error ? caught.message : "验证码无效或已过期。");
    } finally {
      setBusy(false);
    }
  };

  return <main className="signin-screen"><section>
    <div className="signin-brand"><span>念</span>念念</div>
    <p className="eyebrow">BIRTHDAY REMINDER</p>
    <h1>记住重要的人，<br />准时送达心意。</h1>
    <p>登录后，你的生日资料会按账号安全保存，并在不同设备之间同步。</p>
    {step === "phone" ? <form className="signin-form" onSubmit={sendCode}>
      <label htmlFor="signin-phone">中国大陆手机号</label>
      <input id="signin-phone" type="tel" inputMode="tel" autoComplete="tel" required
        placeholder="请输入手机号" value={phone} onChange={(event) => setPhone(event.target.value)} />
      <button type="submit" disabled={busy}>{busy ? "正在发送…" : "发送验证码"}</button>
    </form> : <form className="signin-form" onSubmit={submitCode}>
      <label htmlFor="signin-code">短信验证码</label>
      <input id="signin-code" type="text" inputMode="numeric" autoComplete="one-time-code"
        pattern="[0-9]{6}" maxLength={6} required placeholder="6 位验证码" value={code}
        onChange={(event) => setCode(event.target.value.replace(/\D/g, ""))} />
      <button type="submit" disabled={busy}>{busy ? "正在验证…" : "登录念念"}</button>
      <div className="signin-secondary">
        <button type="button" onClick={() => { setStep("phone"); setCode(""); setMessage(""); }}>更换手机号</button>
        <button type="button" disabled={busy || remaining > 0} onClick={() => void sendCode()}>
          {remaining > 0 ? `${remaining} 秒后重发` : "重新发送"}
        </button>
      </div>
    </form>}
    {message && <p className="signin-message" role="status">{message}</p>}
    <small>验证码仅用于登录，有效期 5 分钟。</small>
  </section><div className="signin-art" aria-hidden="true"><CakeArt /><i>✦</i><b>08 · 26</b></div></main>;
}

function formatToday() {
  return new Intl.DateTimeFormat("zh-CN", { weekday: "long", month: "long", day: "numeric" }).format(new Date()).toUpperCase();
}
