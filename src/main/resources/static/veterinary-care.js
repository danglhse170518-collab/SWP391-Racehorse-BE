'use strict';

// Shared controls use the authenticated api(), run() and DOM helpers from horse-workflow.html.
const veterinary = (() => {
  const severityNames = { MILD: 'Nhẹ', MODERATE: 'Vừa', SEVERE: 'Nặng' };
  const careNames = { VACCINATION: 'Tiêm phòng', DEWORMING: 'Tẩy giun', FARRIER: 'Chăm sóc móng' };
  const date = value => value?.split('-').reverse().join('/');
  const today = () => new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Ho_Chi_Minh' }).format(new Date());
  const time = value => new Date(value).toLocaleString('vi-VN');
  const money = value => Number(value).toLocaleString('vi-VN') + ' đ';

  function grid(parent, title) {
    const group = element('fieldset');
    group.className = 'grid';
    group.append(element('legend', title));
    parent.append(group);
    return group;
  }

  function field(parent, title, type, attributes = {}, choices = {}) {
    const label = element('label', title);
    const control = element(['select', 'textarea'].includes(type) ? type : 'input');
    if (type === 'select') {
      for (const [value, text] of Object.entries(choices)) control.add(new Option(text, value));
    } else if (type !== 'textarea') control.type = type;
    if (type === 'checkbox') label.className = 'row';
    Object.assign(control, attributes);
    label.append(control);
    parent.append(label);
    return control;
  }

  function save(form, text, action) {
    form.className = 'clinical';
    form.append(element('button', text));
    form.addEventListener('submit', event => {
      event.preventDefault();
      run(action);
    });
  }

  function feeField(parent) {
    return field(parent, 'Phí khám (đ)', 'number', { min: 0, max: 999999999999, step: 1 });
  }

  function admissionFields(form) {
    const vitals = grid(form, 'Chỉ số lúc nhập chuồng');
    const heart = field(vitals, 'Nhịp tim (lần/phút)', 'number', { required: true, min: 20, max: 250 });
    const breaths = field(vitals, 'Nhịp thở (lần/phút)', 'number', { required: true, min: 4, max: 150 });
    const temp = field(vitals, 'Thân nhiệt (°C)', 'number', { required: true, min: 35, max: 42, step: 0.1 });
    const fee = feeField(vitals);
    const dates = grid(form, 'Ngày chăm sóc gần nhất · để trống nếu chưa biết');
    const last = Object.values(careNames).map(name => field(dates, name, 'date', { max: today() }));
    return () => ({
      heartRateBpm: heart.valueAsNumber, respiratoryRate: breaths.valueAsNumber, temperatureC: temp.valueAsNumber,
      examFee: fee.value ? fee.valueAsNumber : null, lastVaccinationDate: last[0].value || null,
      lastDewormingDate: last[1].value || null, lastFarrierDate: last[2].value || null
    });
  }

  async function reportForm(list) {
    const horses = await api('/incidents/reportable-horses');
    if (!horses.length) return list.append(element('p', 'Chưa có ngựa trong các ô chuồng bạn phụ trách.'));
    const form = element('form');
    const group = grid(form, 'Báo tình trạng ngựa cho bác sĩ');
    const horse = field(group, 'Ngựa', 'select', { required: true, name: 'horseId' });
    horse.add(new Option('Chọn ô chuồng và ngựa', ''));
    horses.forEach(h => horse.add(new Option(h.stallCode + ' · ' + h.name + ' · ' + h.code, h.id)));
    const type = field(group, 'Dấu hiệu quan sát được', 'select', { required: true, name: 'incidentType' }, {
      OTHER: 'Khác hoặc chưa xác định', OFF_FEED: 'Bỏ ăn', COLIC_SIGNS: 'Dấu hiệu đau bụng · Khẩn', FEVER: 'Sốt · Khẩn',
      HOOF_SCRATCH: 'Trầy móng', LAMENESS: 'Què chân'
    });
    const description = field(form, 'Mô tả tình trạng', 'textarea', {
      required: true, maxLength: 1000, name: 'description', placeholder: 'Quan sát thấy gì, từ khi nào, thay đổi ra sao?'
    });
    const photos = field(form, 'Ảnh nếu có · tối đa 5 ảnh JPG hoặc PNG, mỗi ảnh tối đa 5 MB', 'file',
      { name: 'photos', multiple: true, accept: 'image/jpeg,image/png' });
    type.onchange = photos.onchange = () => {
      description.required = !photos.files.length || type.value === 'OTHER';
    };
    form.append(element('p', 'Bác sĩ phụ trách sẽ nhận thông báo. Sốt và dấu hiệu đau bụng được đánh dấu khẩn.'));
    save(form, 'Gửi bác sĩ', async () => {
      if (photos.files.length > 5 || [...photos.files].some(f => f.size > 5 * 1024 * 1024)) {
        throw new Error('Chọn tối đa 5 ảnh, mỗi ảnh không quá 5 MB.');
      }
      const text = description.value.trim();
      if (description.required && !text) throw new Error('Vui lòng mô tả tình trạng ngựa.');
      const data = new FormData(form);
      const result = photos.files.length
        ? await api('/incidents', 'POST', data)
        : await api('/incidents/condition-reports', 'POST', {
          horseId: Number(horse.value), incidentType: type.value, description: text
        });
      form.reset();
      byId('detail').hidden = true;
      await incidents(0);
      notice('Đã gửi báo cáo #' + result.id + ' về ' + result.horseName + ' cho bác sĩ.');
    });
    list.append(form);
  }

  async function incidents(targetPage) {
    const result = await api('/incidents?page=' + targetPage + '&size=10');
    const list = byId('horses');
    list.replaceChildren();
    if (user.role === 'GROOM') await reportForm(list);
    for (const item of result.items) list.append(incidentCard(item));
    if (!result.items.length) list.append(element('p', 'Chưa có báo cáo sự cố.'));
    renderPagination(result);
  }

  function incidentCard(item) {
    const row = element('article');
    row.className = 'case-report';
    row.dataset.incidentId = item.id;
    const badge = element('span', (item.urgent ? 'Khẩn · ' : '') + item.statusLabel);
    badge.className = item.urgent && item.status !== 'CLOSED' ? 'badge off' : 'badge';
    row.append(badge, element('h3', item.horseName + ' · ' + item.typeLabel),
      element('p', [item.stallCode, item.reportedByName, time(item.reportedAt)].filter(Boolean).join(' · ')));
    if (item.description) row.append(element('p', item.description));
    const images = element('div');
    images.className = 'row';
    for (const url of item.photos) {
      const image = element('img');
      Object.assign(image, { loading: 'lazy', alt: 'Ảnh sự cố của ' + item.horseName, src: url });
      images.append(image);
    }
    row.append(images);
    if (item.handledByName) row.append(element('p', [item.handledByName, item.handlingNote].filter(Boolean).join(' · ')));
    if (user.role === 'VETERINARIAN') {
      const horse = { id: item.horseId, name: item.horseName, code: item.horseCode };
      if (item.status === 'OPEN') row.append(button('Tiếp nhận và khám', async () => {
        const accepted = await api('/incidents/' + item.id + '/acknowledge', 'POST');
        byId('vet-list').value = 'incidents';
        byId('filters').hidden = true;
        await loadList(0);
        await openTreatment(horse, true, accepted);
      }, ''));
      else if (item.status === 'IN_PROGRESS' && item.handledById === user.id) {
        row.append(button('Lập bệnh án', () => openTreatment(horse, true, item), ''));
      } else if (item.status === 'CLOSED') row.append(button('Xem bệnh án', () => openTreatment(horse, false)));
    }
    return row;
  }

  let alertRequest = 0;
  async function loadAlerts() {
    const viewer = user;
    const request = ++alertRequest;
    const panel = byId('case-alerts');
    let alerts;
    try {
      alerts = await api('/incidents/notifications?size=5');
    } catch (error) {
      if (error.status === 401) throw error;
      if (request !== alertRequest || viewer !== user) return;
      panel.hidden = false;
      panel.textContent = 'Chưa tải được thông báo. Hệ thống sẽ tự thử lại.';
      delete panel.dataset.inbox;
      return;
    }
    if (request !== alertRequest || viewer !== user) return;
    const inbox = [viewer.id, alerts.totalItems, ...alerts.items.map(item => item.id)].join('/');
    if (panel.dataset.inbox === inbox) return;
    panel.dataset.inbox = inbox;
    panel.hidden = !alerts.totalItems;
    panel.replaceChildren();
    if (!alerts.totalItems) return;
    const title = viewer.role === 'GROOM' ? 'Phản hồi của bác sĩ' : 'Báo cáo từ Groom';
    panel.append(element('h3', title + ' · ' + alerts.totalItems + ' chưa đọc'));
    for (const alert of alerts.items) {
      const row = element('article');
      const header = element('div');
      header.className = 'row';
      header.append(element('strong', alert.title), element('small', time(alert.createdAt)));
      row.append(header, element('p', alert.content));
      row.append(button('Mở báo cáo', async () => {
        const id = alert.link.split('/').pop();
        const item = await api('/incidents/' + encodeURIComponent(id));
        const listed = byId('horses').querySelector('[data-incident-id="' + item.id + '"]');
        if (listed) listed.replaceWith(incidentCard(item));
        const detail = byId('detail');
        detail.replaceChildren(incidentCard(item));
        detail.hidden = false;
        detail.scrollIntoView({ block: 'start' });
        await api('/notifications/' + alert.id + '/read', 'POST');
        await loadAlerts();
      }));
      panel.append(row);
    }
  }

  async function injuryFields(form, exam = {}) {
    const locations = await api('/treatment/injury-locations');
    const group = grid(form, 'Chấn thương');
    const severity = field(group, 'Mức độ', 'select', { value: exam.severity || '' },
      { '': 'Không ghi nhận mới', ...severityNames });
    const location = field(group, 'Vị trí', 'select', { value: exam.injuryLocation || '' },
      { '': 'Chọn vị trí', ...Object.fromEntries(locations.map(v => [v, v])) });
    const follow = field(group, 'Hẹn tái khám', 'date', { value: exam.followUpDate || '', min: today() });
    return { group, severity, location, follow };
  }

  function medicines(form) {
    const lines = element('div');
    form.append(lines);
    let catalog;
    const rows = new Set();
    form.append(button('Thêm thuốc từ kho', async () => {
      if (!catalog) {
        const [items, stock] = await Promise.all([api('/supplies?category=MEDICINE'), api('/supplies/stocks')]);
        catalog = items.map(item => ({ ...item, available: stock.find(s => s.supplyId === item.id)?.quantity || 0 }));
      }
      if (!catalog.length) throw new Error('Kho chưa có danh mục thuốc đang sử dụng.');
      const line = grid(lines, 'Thuốc');
      const item = field(line, 'Tên thuốc · tồn kho', 'select', { required: true });
      item.add(new Option('Chọn thuốc', ''));
      for (const m of catalog) {
        const option = new Option(m.name + ' · ' + m.available + ' ' + m.unit + ' · ' + money(m.unitPrice), m.id);
        option.disabled = m.available <= 0;
        item.add(option);
      }
      const qty = field(line, 'Số lượng', 'number', { required: true, min: 0.01, step: 0.01 });
      item.onchange = () => { qty.max = catalog.find(m => m.id === Number(item.value))?.available ?? ''; };
      const dose = field(line, 'Liều dùng', 'text', { required: true, maxLength: 100 });
      const days = field(line, 'Số ngày', 'number', { required: true, min: 1 });
      const note = field(line, 'Hướng dẫn', 'text', { maxLength: 500 });
      const read = () => ({ supplyId: Number(item.value), quantity: qty.valueAsNumber, dosage: dose.value.trim(),
        durationDays: days.valueAsNumber, instructions: note.value.trim() || null });
      rows.add(read);
      line.append(button('Xóa dòng', () => { rows.delete(read); line.remove(); }));
    }));
    return () => [...rows].map(read => read());
  }

  async function clinicalForm(horse, incident, locked) {
    const form = element('form');
    form.append(element('h3', incident ? 'Khám sự cố #' + incident.id + ' · ' + incident.typeLabel : 'Tái khám'));
    if (incident) {
      form.append(element('p', ['Groom ' + incident.reportedByName, incident.stallCode, time(incident.reportedAt),
        incident.description].filter(Boolean).join(' · ')));
    }
    const symptoms = field(form, 'Triệu chứng', 'textarea', { required: !!incident, maxLength: 1000 });
    const diagnosis = field(form, 'Chẩn đoán', 'textarea', { required: true, maxLength: 1000 });
    const plan = field(form, 'Phác đồ và diễn biến', 'textarea', { maxLength: 1000 });
    const careWarning = incident && field(form, 'Cảnh báo và lưu ý cho Groom (nếu có)', 'textarea',
      { maxLength: 250, placeholder: 'Ghi nội dung cần theo dõi hoặc báo lại cho bác sĩ' });
    const values = grid(form, 'Kết quả khám');
    const weight = field(values, 'Cân nặng (kg)', 'number', { min: 50, max: 1500, step: 0.1 });
    const fee = feeField(values);
    const health = incident ? field(values, 'Khi không có chấn thương', 'select', {},
      { MONITORING: 'Theo dõi', ELIGIBLE: 'Đủ sức khỏe' }) : null;
    const recovered = !incident && field(values, 'Xác nhận đã hồi phục', 'checkbox');
    const { group, severity, location, follow } = await injuryFields(form);
    const schedule = grid(form, 'Kế hoạch theo dõi');
    const mode = field(schedule, 'Hình thức', 'select', {}, {
      DAILY: 'Hằng ngày', INTERVAL: 'Cách ngày theo chu kỳ', APPOINTMENT: 'Chỉ hẹn tái khám',
      ...(incident && !locked ? { NONE: 'Không cần theo dõi' } : {})
    });
    schedule.append(follow.parentElement);
    const start = field(schedule, 'Từ ngày', 'date', { min: today(), required: true });
    const end = field(schedule, 'Đến hết ngày', 'date', { required: true });
    const interval = field(schedule, 'Số ngày giữa hai lần', 'number', { min: 2, required: true });
    const shift = field(schedule, 'Ca kiểm tra', 'select', {}, { MORNING: 'Sáng', AFTERNOON: 'Chiều' });
    const stage = field(schedule, 'Giai đoạn', 'text', { maxLength: 100 });
    const note = field(schedule, 'Lưu ý theo dõi', 'textarea', { maxLength: 500 });
    schedule.append(element('p', 'Chủ nhật chỉ trực cấp cứu. Hết đợt theo dõi, bác sĩ cần đánh giá lại.'));
    function refreshPlan() {
      schedule.hidden = schedule.disabled = !!recovered?.checked;
      const repeat = ['DAILY', 'INTERVAL'].includes(mode.value);
      for (const input of [start, end, interval, shift, stage, note, follow]) {
        const visible = input === follow ? mode.value === 'APPOINTMENT' :
          input === interval ? mode.value === 'INTERVAL' :
          input === start || input === end ? repeat : mode.value !== 'NONE';
        input.disabled = input.parentElement.hidden = !visible;
      }
      follow.required = mode.value === 'APPOINTMENT';
      end.min = start.value || today();
    }
    start.onchange = refreshPlan;
    mode.onchange = () => {
      if (health && !health.disabled) health.value = mode.value === 'NONE' ? 'ELIGIBLE' : 'MONITORING';
      refreshPlan();
    };
    if (health) health.onchange = () => {
      if (health.value === 'ELIGIBLE') mode.value = 'NONE';
      else if (mode.value === 'NONE') mode.value = 'DAILY';
      refreshPlan();
    };
    const lock = !locked && field(group, 'Khóa huấn luyện', 'checkbox');
    const reason = !locked && field(group, 'Lý do khóa', 'text', { maxLength: 500 });
    const warning = element('p');
    warning.className = 'danger';
    group.append(warning);
    function update() {
      refreshPlan();
      group.hidden = group.disabled = !!recovered?.checked;
      location.required = !!severity.value;
      if (lock) {
        lock.disabled = severity.value === 'SEVERE';
        if (lock.disabled) lock.checked = true;
        reason.disabled = !lock.checked;
        reason.required = lock.checked && !lock.disabled;
        reason.placeholder = lock.disabled ? 'Mặc định là Chấn thương nặng' : 'Nhập lý do khi chọn khóa tập';
      }
      if (health) {
        health.disabled = !!severity.value || locked || !!lock?.checked;
        const none = mode.querySelector('option[value="NONE"]');
        if (none) none.disabled = health.disabled;
        if (health.disabled && mode.value === 'NONE') {
          mode.value = 'DAILY';
          health.value = 'MONITORING';
          refreshPlan();
        }
      }
      warning.textContent = locked ? 'Ngựa đang bị khóa huấn luyện.' : lock.checked
        ? 'Khóa tập sẽ hủy buổi Vừa, Nặng đã lên lịch và lượt đua sắp tới. HLV cần xếp lại sau khi gỡ khóa.'
        : severity.value === 'MODERATE' ? 'Chấn thương sẽ hủy lượt đăng ký đua sắp tới.' : '';
    }
    severity.onchange = () => { if (lock?.disabled) lock.checked = false; update(); };
    if (recovered) recovered.onchange = update;
    if (lock) lock.onchange = update;
    update();
    const prescription = medicines(form);
    save(form, 'Lưu bệnh án', async () => {
      const healed = !!recovered?.checked;
      if (!healed && lock?.checked && reason.required && !reason.value.trim()) {
        throw new Error('Vui lòng nhập lý do khóa huấn luyện.');
      }
      const body = {
        symptoms: symptoms.value.trim() || null, diagnosis: diagnosis.value.trim(), treatmentPlan: plan.value.trim() || null,
        weightKg: weight.value ? weight.valueAsNumber : null, examFee: fee.value ? fee.valueAsNumber : null,
        recovered: incident ? null : healed, severity: healed ? null : severity.value || null,
        injuryLocation: healed ? null : location.value || null, followUpDate: healed || follow.disabled ? null : follow.value,
        monitoring: healed || mode.value === 'NONE' ? { mode: 'NONE' } : {
          mode: mode.value, shiftType: shift.value, stage: stage.value.trim(), note: note.value.trim(),
          startDate: start.disabled ? null : start.value, endDate: end.disabled ? null : end.value,
          intervalDays: interval.disabled ? null : interval.valueAsNumber
        },
        placeLock: !healed && !!lock?.checked, lockReason: !healed && lock?.checked ? reason.value.trim() : null,
        careWarning: incident ? careWarning.value.trim() || null : null,
        healthStatus: health?.value || null, medicines: prescription()
      };
      const path = incident ? '/incidents/' + incident.id + '/exam' : '/horses/' + horse.id + '/treatment-exams';
      const result = await api(path, 'POST', body);
      form.remove();
      await loadList(page);
      await openTreatment(horse, !healed && mode.value !== 'NONE');
      const message = incident ? 'Đã lưu bệnh án và thông báo kết quả cho Groom.'
        : healed && locked ? 'Đã xác nhận hồi phục. Bác sĩ có thể gỡ khóa.' : 'Đã lưu bệnh án.';
      notice([message, result.lock ? 'Đã khóa tập và hủy ' + result.lock.canceledSessions + ' buổi.' : '',
        ...(result.lock?.warnings || [])].filter(Boolean).join(' '));
    });
    return form;
  }

  async function openTreatment(horse, canRecord, incident = null) {
    const detail = byId('detail');
    const base = '/horses/' + horse.id;
    const history = element('section');
    const locks = await api(base + '/training-lock');
    const locked = locks.some(l => !l.liftedAt) || !!horse.trainingLocked;
    let latest;
    try {
      latest = await showMedicalHistory(history, horse.id, false);
    } catch (error) {
      if (error.status !== 403) throw error;
      history.append(element('p', 'Hồ sơ y tế chỉ dành cho bác sĩ phụ trách hoặc đang điều trị.'));
    }
    detail.replaceChildren(element('h3', horse.name + ' · ' + horse.code));
    detail.hidden = false;
    const cleared = locked && latest?.recovered && locks.every(l => l.liftedAt ||
      (latest.id > l.medicalRecordId && latest.examDate >= l.placedAt));
    const controls = element('div');
    controls.className = 'row';
    controls.append(element('strong', locked ? 'Đang khóa huấn luyện' : 'Không có khóa huấn luyện'));
    if (!locked || cleared) {
      controls.append(button(locked ? 'Gỡ khóa sau tái khám' : 'Khóa tập khẩn cấp', () => {
        const form = element('form');
        const reason = field(form, locked ? 'Lý do gỡ khóa' : 'Lý do khóa', 'text', { required: true, maxLength: 500 });
        if (!locked) form.append(element('p', 'Các buổi Vừa, Nặng và lượt đua sắp tới sẽ bị hủy. Gỡ khóa không khôi phục lịch cũ.'));
        save(form, locked ? 'Xác nhận gỡ khóa' : 'Xác nhận khóa tập', async () => {
          const result = await api(base + '/training-lock' + (locked ? '/lift' : ''), 'POST', { reason: reason.value.trim() });
          form.remove();
          await loadList(page);
          await openTreatment({ ...horse, trainingLocked: result.trainingLocked }, result.trainingLocked, incident);
          notice([locked ? 'Đã gỡ khóa và thông báo cho huấn luyện viên, chủ ngựa.' :
            'Đã khóa tập. Số buổi bị hủy là ' + result.canceledSessions + '.', ...result.warnings].join(' '));
        });
        form.append(button('Quay lại', () => { form.remove(); controls.hidden = false; }));
        controls.hidden = true;
        controls.after(form);
        reason.focus();
      }));
    } else controls.append(element('p', 'Cần tái khám xác nhận hồi phục trước khi gỡ khóa.'));
    detail.append(controls);
    if (latest) {
      const m = await api(base + '/monitoring-plan');
      const states = { ACTIVE: 'Đang theo dõi', REVIEW_REQUIRED: 'Hết đợt, cần khám đánh giá lại',
        WAITING_UNLOCK: 'Đã hồi phục, chờ bác sĩ mở khóa', OVERDUE: 'Quá hạn tái khám',
        DUE: 'Tái khám hôm nay', SCHEDULED: 'Đã lên lịch' };
      if (states[m.status]) {
        const summary = element('p', [states[m.status], m.stage,
          m.followUpDate || (m.startDate && (m.startDate + ' đến ' + m.endDate)),
          !m.followUpDate && m.intervalDays && ('Mỗi ' + m.intervalDays + ' ngày'),
          { MORNING: 'Ca sáng', AFTERNOON: 'Ca chiều' }[m.shiftType], m.note].filter(Boolean).join(' · '));
        if (['REVIEW_REQUIRED', 'OVERDUE'].includes(m.status)) summary.className = 'danger';
        detail.append(summary);
      }
    }
    if (incident || (canRecord && !cleared)) detail.append(await clinicalForm(horse, incident, locked));
    if (locks.length) {
      const box = element('details');
      box.append(element('summary', 'Lịch sử khóa huấn luyện (' + locks.length + ')'));
      for (const l of locks) {
        box.append(element('p', 'Khóa · ' + time(l.placedAt) + ' · ' + l.placedBy + ' · ' + l.reason));
        if (l.liftedAt) box.append(element('p', 'Gỡ · ' + time(l.liftedAt) + ' · ' + l.liftedBy + ' · ' +
          (l.liftReason || '') + (l.recoveryRecordId ? ' · Phiếu #' + l.recoveryRecordId : '')));
      }
      detail.append(box);
    }
    detail.append(history);
    detail.scrollIntoView({ block: 'start' });
  }

  function recordDetails(row, exam, refresh) {
    const injury = [exam.symptoms, exam.injuryLocation, severityNames[exam.severity]].filter(Boolean);
    if (injury.length) row.append(element('p', injury.join(' · ')));
    if (exam.incidentId) row.append(element('p', 'Sự cố #' + exam.incidentId));
    if (exam.recovered) row.append(element('strong', 'Đã xác nhận hồi phục'));
    if (exam.followUpDate) row.append(element('p', 'Hẹn tái khám ngày ' + date(exam.followUpDate)));
    const health = exam.admissionHealth;
    if (health?.heartRateBpm) row.append(element('p', 'Nhịp tim ' + health.heartRateBpm + ' lần/phút · Nhịp thở ' +
      health.respiratoryRate + ' lần/phút · ' + health.temperatureC + ' °C'));
    if (exam.examFee != null) row.append(element('p', 'Phí khám ' + money(exam.examFee)));
    for (const m of exam.medicines) row.append(element('p', [m.name, m.quantity + ' ' + m.unit, m.dosage,
      m.durationDays + ' ngày', m.instructions].filter(Boolean).join(' · ')));
    for (const n of exam.notes) row.append(element('p', time(n.createdAt) + ' · ' + n.vetName + ' · ' + n.note));
    if (user.role !== 'VETERINARIAN') return;
    const path = '/medical-records/' + exam.id;
    const buttons = element('div');
    buttons.className = 'row';
    const panel = element('div');
    buttons.append(button('Thêm ghi chú', () => {
      const form = element('form');
      const note = field(form, 'Nội dung theo dõi', 'textarea', { required: true, maxLength: 1000 });
      save(form, 'Lưu ghi chú', async () => {
        await api(path + '/notes', 'POST', { note: note.value.trim() });
        await refresh();
      });
      panel.replaceChildren(form);
    }));
    if (user.id === exam.vetId && Date.now() - new Date(exam.examDate) < 86400000) {
      buttons.append(button('Sửa bệnh án', async () => {
        const form = element('form');
        const symptoms = field(form, 'Triệu chứng', 'textarea', { value: exam.symptoms || '', maxLength: 1000 });
        const diagnosis = field(form, 'Chẩn đoán', 'textarea', { value: exam.diagnosis || '', required: true, maxLength: 1000 });
        const plan = field(form, 'Phác đồ', 'textarea', { value: exam.treatmentPlan || '', maxLength: 1000 });
        const injury = !exam.recovered && exam.examType !== 'ADMISSION' ? await injuryFields(form, exam) : null;
        if (injury) form.append(element('p', 'Mức Vừa và Nặng sẽ hủy lượt đua sắp tới. Mức Nặng còn tự khóa tập và hủy buổi Vừa, Nặng.'));
        save(form, 'Cập nhật', async () => {
          const data = { symptoms: symptoms.value.trim(), diagnosis: diagnosis.value.trim(), treatmentPlan: plan.value.trim() };
          if (injury) Object.assign(data, { injuryLocation: injury.location.value || null, severity: injury.severity.value || null,
            followUpDate: injury.follow.value || null });
          await api(path, 'PATCH', data);
          await refresh();
          notice('Đã cập nhật bệnh án.');
        });
        panel.replaceChildren(form);
      }));
    }
    row.append(buttons, panel);
  }

  async function healthMap() {
    const data = await api('/treatment/health-map');
    const list = byId('horses');
    list.replaceChildren();
    renderPagination({ page: 0, totalPages: 1 });
    if (!data.length) list.append(element('p', 'Chưa có ngựa đang ở chuồng.'));
    let area, cards;
    for (const h of data) {
      if (area !== h.area) {
        area = h.area;
        cards = element('div');
        cards.className = 'grid';
        list.append(element('h3', area), cards);
      }
      const card = element('article');
      card.className = 'health-card';
      card.dataset.status = h.healthStatus;
      card.append(element('strong', h.stall + ' · ' + h.name),
        element('p', (healthLabels[h.healthStatus] || 'Chưa khám') + (h.trainingLocked ? ' · Khóa tập' : '')),
        button('Hồ sơ y tế', () => openTreatment({ ...h, id: h.horseId }, h.trainingLocked || h.healthStatus !== 'ELIGIBLE')));
      cards.append(card);
    }
  }

  async function calendar(status = 'SCHEDULED') {
    const items = await api('/preventive-care?status=' + status);
    const list = byId('horses');
    const actions = element('div');
    actions.className = 'row';
    for (const [code, label] of Object.entries({ SCHEDULED: 'Sắp tới và quá hạn', COMPLETED: 'Đã hoàn tất', CANCELED: 'Đã hủy' })) {
      actions.append(button(label, () => calendar(code), status === code ? '' : 'secondary'));
    }
    actions.append(button('Thêm lịch', () => scheduleForm()));
    list.replaceChildren(actions);
    byId('detail').hidden = true;
    renderPagination({ page: 0, totalPages: 1 });
    if (!items.length) list.append(element('p', 'Không có lịch trong nhóm này.'));
    for (const item of items) {
      const row = element('article');
      const due = element('p', (item.overdue ? 'Quá hạn · ' : 'Ngày hẹn · ') + date(item.dueDate));
      if (item.overdue) due.className = 'overdue';
      row.append(element('h3', item.horseName + ' · ' + careNames[item.type]), due);
      if (item.note) row.append(element('p', item.note));
      if (item.completedAt) row.append(element('p', 'Đã thực hiện · ' + time(item.completedAt)));
      if (status === 'SCHEDULED') {
        const buttons = element('div');
        buttons.className = 'row';
        buttons.append(button('Đã thực hiện', async () => {
          const result = await api('/preventive-care/' + item.id + '/complete', 'POST');
          await calendar();
          notice(result.nextScheduleId ? 'Đã ghi nhận. Đã có lịch kế tiếp.' : 'Đã ghi nhận hoàn tất.');
        }, ''), button('Sửa lịch', () => scheduleForm(item)), button('Hủy lịch', async () => {
          if (!confirm('Hủy lịch ' + careNames[item.type] + ' của ' + item.horseName + '?')) return;
          await api('/preventive-care/' + item.id + '/cancel', 'POST');
          await calendar();
        }));
        row.append(buttons);
      }
      list.append(row);
    }
  }

  async function scheduleForm(item) {
    const form = element('form');
    let horse, type, scheduled, existing;
    const warning = element('div');
    function checkSchedule() {
      existing = ['VACCINATION', 'DEWORMING'].includes(type.value)
        && scheduled.find(row => row.horseId === Number(horse.value) && row.type === type.value);
      warning.replaceChildren();
      form.lastElementChild.hidden = !!existing;
      if (existing) {
        const row = existing;
        warning.append(element('p', row.horseName + ' đã có lịch ' + careNames[row.type].toLowerCase()
          + ' ngày ' + date(row.dueDate) + (row.overdue ? ' (quá hạn).' : '.')),
          button('Sửa lịch hiện có', () => scheduleForm(row)));
      }
    }
    if (!item) {
      const [horses, pending] = await Promise.all([
        api('/treatment/health-map'), api('/preventive-care?status=SCHEDULED')
      ]);
      scheduled = pending;
      horse = field(form, 'Ngựa', 'select', { required: true });
      horse.add(new Option('Chọn ngựa', ''));
      horses.forEach(h => horse.add(new Option(h.stall + ' · ' + h.name, h.horseId)));
      type = field(form, 'Chăm sóc', 'select', {}, careNames);
      horse.onchange = type.onchange = checkSchedule;
      form.append(warning);
    } else form.append(element('h3', item.horseName + ' · ' + careNames[item.type]));
    const due = field(form, 'Ngày hẹn', 'date', { required: true, min: today(), value: item?.dueDate || '' });
    const repeat = field(form, item?.standardInterval ? 'Lặp sau (ngày) · để trống để giữ chu kỳ mặc định'
      : 'Lặp sau (ngày) · để trống nếu chỉ thực hiện một lần', 'number', { min: 1, max: 3650, value: item?.repeatEveryDays || '' });
    const note = field(form, 'Ghi chú', 'textarea', { maxLength: 500, value: item?.note || '' });
    save(form, 'Lưu lịch', async () => {
      const schedule = { dueDate: due.value, repeatEveryDays: repeat.value ? repeat.valueAsNumber : null, note: note.value.trim() };
      if (item) await api('/preventive-care/' + item.id, 'PUT', schedule);
      else {
        if (existing) return;
        try {
          await api('/preventive-care', 'POST', { horseId: Number(horse.value), type: type.value, schedule });
        } catch (error) {
          if (error.status === 409) {
            scheduled = await api('/preventive-care?status=SCHEDULED');
            checkSchedule();
          }
          throw error;
        }
      }
      await calendar();
    });
    const detail = byId('detail');
    detail.replaceChildren(form);
    detail.hidden = false;
    detail.scrollIntoView({ block: 'start' });
  }

  const shiftNames = { MORNING: 'Sáng 08:00–12:00', AFTERNOON: 'Chiều 13:00–17:00' };

  async function planForm(selected) {
    const data = await api('/routine-exams/plans');
    if (user?.role !== 'CLUB_MANAGER') return;
    const panel = byId('routine-config');
    const drafts = new Map();
    for (const form of panel.querySelectorAll('form[data-dirty]')) {
      if (form.dataset.area !== String(selected)) {
        drafts.set(form.dataset.area, [form.elements.start.value, form.elements.shift.value]);
      }
    }
    panel.replaceChildren();
    if (!data.areas.length) return panel.append(element('p', 'Chưa có khu chuồng để lên lịch.'));
    panel.append(element('p', 'Thứ Hai hằng tuần, trừ ngày nghỉ của câu lạc bộ. Lưu từng khu riêng. Các bác sĩ trực đúng ca cùng phụ trách khám.'));
    const plans = new Map(data.plans.map(plan => [plan.areaId, plan]));
    let focus;
    for (const area of data.areas) {
      const plan = plans.get(area.id);
      const path = '/routine-exams/plans/' + area.id;
      const card = element('article');
      card.className = 'area-plan';
      if (String(area.id) === String(selected)) focus = card;
      const heading = element('div');
      heading.className = 'row';
      heading.append(element('h3', area.name), element('span', plan
        ? 'Đã lưu · ' + shiftNames[plan.shifts.MONDAY] + ' · Từ ' + date(plan.startDate)
        : 'Chưa thiết lập'));
      const form = element('form');
      form.dataset.area = String(area.id);
      const fields = element('div');
      fields.className = 'grid';
      const start = field(fields, 'Áp dụng từ ngày', 'date', {
        name: 'start', required: true, value: plan?.startDate || data.today,
        min: plan?.startDate < data.today ? plan.startDate : data.today
      });
      const shift = field(fields, 'Ca khám thứ Hai', 'select', { name: 'shift', required: true }, shiftNames);
      shift.value = plan?.shifts.MONDAY || 'MORNING';
      const actions = element('div');
      actions.className = 'row';
      const state = element('small');
      function changed() {
        form.dataset.dirty = 'true';
        state.textContent = 'Chưa lưu thay đổi';
      }
      form.oninput = changed;
      const draft = drafts.get(form.dataset.area);
      if (draft) {
        [start.value, shift.value] = draft;
        changed();
      }
      actions.append(element('button', 'Lưu lịch ' + area.name));
      if (plan) actions.append(button('Dừng lịch', async () => {
        if (!confirm('Dừng lịch khám của ' + area.name + '? Các lượt đã có phiếu vẫn được giữ.')) return;
        await api(path, 'DELETE');
        await planForm(area.id);
        notice('Đã dừng lịch khám của ' + area.name + '.');
      }));
      actions.append(button('Tải lại', () => planForm(area.id)), state);
      form.append(fields, actions);
      form.onsubmit = event => {
        event.preventDefault();
        run(async () => {
          await api(path, 'PUT', { startDate: start.value, intervalWeeks: 1, shifts: { MONDAY: shift.value } });
          await planForm(area.id);
          notice('Đã lưu lịch khám của ' + area.name + '.');
        });
      };
      card.append(heading, form);
      const rounds = data.rounds.filter(r => r.areaId === area.id && r.scheduledFor >= data.today);
      if (rounds.length) {
        for (const round of rounds) card.append(roundRow(round, data.today));
      } else if (plan) {
        card.append(element('p', 'Chưa có lượt khám từ hôm nay đến hết thứ Hai kế tiếp.'));
      }
      panel.append(card);
    }
    focus?.scrollIntoView({ block: 'nearest' });
  }

  function roundRow(round, today) {
    const row = element('div');
    row.className = 'round';
    const names = round.onDuty.map(v => v.name);
    const label = element('strong', names.join(', ') || 'Chưa có ca trực');
    if (!names.length) label.className = 'overdue';
    row.append(element('p', date(round.scheduledFor) + ' · ' + shiftNames[round.shiftType]), label);
    if (round.scheduledFor < today || names.length >= 3) return row;
    const controls = element('div');
    controls.className = 'row';
    row.append(controls);
    controls.append(button('Bổ sung ca trực', async () => {
      const { vets } = await api('/staff-accounts/workload');
      controls.replaceChildren();
      const options = vets.filter(v => !round.onDuty.some(duty => duty.id === v.id));
      if (!options.length) return controls.append(element('p', 'Không còn bác sĩ để bổ sung vào ca này.'));
      const vet = field(controls, 'Bác sĩ trực', 'select');
      options.forEach(v => vet.add(new Option(v.fullName, v.id)));
      controls.append(button('Tạo ca trực', async () => {
        await api('/vet-shifts', 'POST', { vetId: Number(vet.value), shiftDate: round.scheduledFor, shiftType: round.shiftType });
        await planForm();
        notice('Đã bổ sung bác sĩ vào lịch trực.');
      }));
    }));
    return row;
  }

  return { planForm, admissionFields, feeField, loadAlerts, incidents, calendar, healthMap, openTreatment, recordDetails };
})();
