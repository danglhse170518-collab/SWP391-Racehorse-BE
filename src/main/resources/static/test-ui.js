'use strict';
const $ = id => document.getElementById(id);
const sessionKey = 'rtms-test-session';
let session;
try { session = JSON.parse(sessionStorage.getItem(sessionKey) || 'null'); } catch { sessionStorage.removeItem(sessionKey); }
const pageType = document.body.dataset.page;
const registrationLabels = { DRAFT: 'Bản nháp', SUBMITTED: 'Chờ duyệt', APPROVED: 'Đã duyệt', REJECTED: 'Bị trả lại' };
const roleLabels = { HORSE_OWNER: 'Chủ ngựa', CLUB_MANAGER: 'Quản lý', VETERINARIAN: 'Bác sĩ thú y', HEAD_TRAINER: 'Huấn luyện viên', GROOM: 'Người chăm ngựa' };
function notice(message, error = false) { $('notice').hidden = false; $('notice').classList.toggle('error', error); $('notice').textContent = message; }
function storeSession(data) { session = data; sessionStorage.setItem(sessionKey, JSON.stringify(data)); }
function clearSession() { session = null; sessionStorage.removeItem(sessionKey); }
function isOwner() { return session?.user?.role === 'HORSE_OWNER'; }
function isManager() { return session?.user?.role === 'CLUB_MANAGER'; }
function registrationOf(horse) { return horse.registrationStatus || 'APPROVED'; }
function editable(horse) { return isOwner() && String(horse.ownerId) === String(session.user.id) && ['DRAFT', 'REJECTED'].includes(registrationOf(horse)); }
async function api(path, method = 'GET', body) {
  const publicAuth = ['/api/auth/login', '/api/auth/register'].includes(path);
  const headers = { Accept: 'application/json' };
  if (session?.accessToken && !publicAuth) headers.Authorization = 'Bearer ' + session.accessToken;
  const multipart = body instanceof FormData;
  if (body !== undefined && !multipart) headers['Content-Type'] = 'application/json';
  let response;
  try { response = await fetch(path, { method, headers, body: body === undefined ? undefined : multipart ? body : JSON.stringify(body), signal: AbortSignal.timeout(multipart ? 150000 : 20000) }); }
  catch { throw new Error('Không kết nối được backend hoặc yêu cầu quá thời gian. Kiểm tra server trước khi thử lại.'); }
  const text = await response.text();
  let data; try { data = text ? JSON.parse(text) : null; } catch { data = { message: text }; }
  if ($('response') && !path.startsWith('/api/auth/')) $('response').textContent = method + ' ' + path + '\nHTTP ' + response.status + '\n' + JSON.stringify(data, null, 2);
  if (!response.ok) {
    if (response.status === 401 && !publicAuth) { clearSession(); location.replace('/login.html'); }
    const fields = data?.errors ? '\n' + Object.entries(data.errors).map(([key, value]) => key + ': ' + value).join('\n') : '';
    throw new Error((data?.message || 'Yêu cầu thất bại') + ' (HTTP ' + response.status + ')' + fields);
  }
  return data;
}
async function busy(button, work, onError = error => notice(error.message, true)) {
  button.disabled = true;
  try { await work(); } catch (error) { onError(error); } finally { button.disabled = false; }
}
if (pageType === 'login') {
  function authMode(mode) {
    $('loginForm').hidden = mode !== 'login'; $('registerForm').hidden = mode !== 'register'; $('passwordForm').hidden = mode !== 'password';
    $('authTabs').hidden = mode === 'password';
    $('authTitle').textContent = mode === 'register' ? 'Đăng ký chủ ngựa' : mode === 'password' ? 'Hoàn tất đăng nhập' : 'Đăng nhập';
    for (const [id, active] of [['showLogin', mode === 'login'], ['showRegister', mode === 'register']]) { $(id).classList.toggle('secondary', !active); $(id).setAttribute('aria-pressed', String(active)); }
  }
  function acceptLogin(data) {
    if (!data?.accessToken || !data.user) throw new Error('Backend chưa trả phiên đăng nhập hợp lệ.');
    storeSession(data);
    if (data.mustChangePassword) { authMode('password'); notice('Đăng nhập thành công. Hãy đổi mật khẩu để tiếp tục.'); }
    else location.replace('/horse-test.html');
  }
  $('showLogin').onclick = () => { $('notice').hidden = true; authMode('login'); };
  $('showRegister').onclick = () => { $('notice').hidden = true; authMode('register'); };
  if (session?.mustChangePassword) authMode('password');
  $('loginForm').onsubmit = event => {
    event.preventDefault(); const form = event.currentTarget; const body = Object.fromEntries(new FormData(form));
    busy(form.querySelector('button'), async () => { clearSession(); const data = await api('/api/auth/login', 'POST', body); form.reset(); acceptLogin(data); });
  };
  $('registerForm').onsubmit = event => {
    event.preventDefault(); const form = event.currentTarget; const body = Object.fromEntries(new FormData(form));
    body.fullName = body.fullName.trim(); body.email = body.email.trim(); body.phone = body.phone.trim();
    if (!body.fullName || !body.phone) return notice('Vui lòng nhập họ tên và số điện thoại.', true);
    if (body.password !== body.confirmPassword) return notice('Mật khẩu xác nhận không khớp.', true);
    busy(form.querySelector('button'), async () => { clearSession(); const data = await api('/api/auth/register', 'POST', body); form.reset(); acceptLogin(data); });
  };
  $('passwordForm').onsubmit = event => {
    event.preventDefault(); const form = event.currentTarget; const body = Object.fromEntries(new FormData(form));
    if (body.newPassword !== body.confirmPassword) return notice('Mật khẩu xác nhận không khớp.', true);
    busy(form.querySelector('button'), async () => { const data = await api('/api/auth/change-password', 'POST', body); form.reset(); acceptLogin(data); });
  };
  $('cancelPassword').onclick = () => { clearSession(); location.reload(); };
}
if (pageType === 'horses') {
  let page = 0, selectedId = null, totalPages = 0, loadVersion = 0;
  let previewUrl = null, needsPhoto = false, editorBusy = false, reviewBusy = false, reviewHorseId = null;
  let autoSubmitOnSave = false, pendingSubmit = false, submissionAttempted = false;
  let uploadLimits = null, uploadLimitsPromise = null;
  const form = $('horseForm');
  const f = name => form.elements.namedItem(name);
  const labels = { id: 'ID', code: 'Mã ngựa', name: 'Tên', sex: 'Giới tính', breed: 'Giống', birthDate: 'Ngày sinh', color: 'Màu lông', microchipId: 'Microchip', registrationNo: 'Số đăng ký', ownerId: 'ID chủ', sireId: 'ID bố', damId: 'ID mẹ', external: 'Ngựa bên ngoài', weightKg: 'Cân nặng (kg)', declaredMedicalHistory: 'Lịch sử y tế', lifeStatus: 'Trạng thái ngựa', healthStatus: 'Sức khỏe', trainerId: 'ID huấn luyện viên', vetId: 'ID bác sĩ', stallId: 'ID chuồng', createdAt: 'Ngày tạo', photoUrl: 'URL ảnh', registrationStatus: 'Trạng thái hồ sơ', reviewReason: 'Lý do trả lại', reviewedAt: 'Thời điểm xét duyệt', reviewedById: 'ID người xét duyệt' };
  function safeImage(image, url) {
    image.hidden = true; image.removeAttribute('src');
    if (!url) return;
    try { const parsed = new URL(url, location.origin); if (!['http:', 'https:'].includes(parsed.protocol)) return; image.src = parsed.href; image.hidden = false; } catch { /* Keep unavailable image hidden. */ }
  }
  function previewPhoto(url) {
    if (previewUrl) { URL.revokeObjectURL(previewUrl); previewUrl = null; }
    safeImage($('photoPreview'), url);
  }
  function formatBytes(bytes) {
    if (bytes >= 1024 * 1024) return (bytes / (1024 * 1024)).toLocaleString('vi-VN', { maximumFractionDigits: 2 }) + ' MB';
    if (bytes >= 1024) return (bytes / 1024).toLocaleString('vi-VN', { maximumFractionDigits: 2 }) + ' KB';
    return bytes + ' byte';
  }
  function uploadControls() {
    const unavailable = !uploadLimits || !!uploadLimitsPromise;
    $('create').disabled = unavailable;
    if (!editorBusy) { $('save').disabled = unavailable; $('horsePhoto').disabled = unavailable || pendingSubmit; }
  }
  async function loadUploadLimits() {
    if (uploadLimitsPromise) return uploadLimitsPromise;
    uploadLimits = null; $('photoHint').textContent = 'Đang tải giới hạn ảnh từ backend…';
    uploadLimitsPromise = (async () => {
      try {
        const data = await api('/api/upload-limits');
        if (!Number.isSafeInteger(data?.maxFileBytes) || data.maxFileBytes < 1 || !Number.isSafeInteger(data.maxRequestBytes) || data.maxRequestBytes < data.maxFileBytes || !Array.isArray(data.photoTypes) || !data.photoTypes.length || data.photoTypes.some(type => typeof type !== 'string' || !/^image\/[a-z0-9.+-]+$/i.test(type))) throw new Error('Backend trả giới hạn ảnh không hợp lệ.');
        uploadLimits = { maxFileBytes: data.maxFileBytes, maxRequestBytes: data.maxRequestBytes, photoTypes: [...data.photoTypes] };
        $('horsePhoto').accept = uploadLimits.photoTypes.join(',');
        const names = { 'image/jpeg': 'JPG', 'image/png': 'PNG', 'image/webp': 'WEBP' };
        $('photoHint').textContent = uploadLimits.photoTypes.map(type => names[type] || type).join(', ') + ', tối đa ' + formatBytes(uploadLimits.maxFileBytes) + '. Giữ nguyên file gốc khi tải lên, không nén hoặc đổi kích thước. Cloudinary có thể áp dụng giới hạn riêng cho tài khoản.';
      } catch (error) {
        $('photoHint').textContent = 'Chưa tải được giới hạn ảnh. Nhấn “Tải lại” trong danh sách để thử lại trước khi tạo hoặc sửa hồ sơ.';
        throw new Error('Chưa tải được giới hạn ảnh từ backend. ' + error.message);
      } finally { uploadLimitsPromise = null; uploadControls(); }
    })();
    uploadControls();
    return uploadLimitsPromise;
  }
  function requireUploadLimits() {
    if (!uploadLimits || uploadLimitsPromise) throw new Error('Chưa có giới hạn ảnh hợp lệ từ backend. Nhấn “Tải lại” rồi thử lại.');
  }
  function validatePhoto(file) {
    requireUploadLimits();
    if (!uploadLimits.photoTypes.includes(file.type)) throw new Error('Định dạng ảnh chưa được backend hỗ trợ. ' + $('photoHint').textContent);
    if (file.size > uploadLimits.maxFileBytes || file.size === 0) throw new Error('Ảnh phải có dữ liệu và không vượt quá ' + formatBytes(uploadLimits.maxFileBytes) + '.');
  }
  $('horsePhoto').onchange = () => {
    const file = $('horsePhoto').files[0]; $('formError').textContent = '';
    try { previewPhoto(null); if (file) { validatePhoto(file); previewUrl = URL.createObjectURL(file); $('photoPreview').src = previewUrl; $('photoPreview').hidden = false; } }
    catch (error) { $('horsePhoto').value = ''; $('formError').textContent = error.message; }
  };
  for (const button of document.querySelectorAll('[data-close]')) button.onclick = () => {
    if ((button.dataset.close === 'editor' && editorBusy) || (['approval', 'rejection'].includes(button.dataset.close) && reviewBusy)) return;
    $(button.dataset.close).close();
  };
  $('editor').addEventListener('close', () => { previewPhoto(null); if (selectedId !== null && !editorBusy) load().catch(error => notice(error.message, true)); });
  $('editor').addEventListener('cancel', event => { if (editorBusy) event.preventDefault(); });
  for (const id of ['approval', 'rejection']) $(id).addEventListener('cancel', event => { if (reviewBusy) event.preventDefault(); });
  function addAction(group, title, action, horse, className = 'secondary', disabledReason = '') {
    const button = document.createElement('button'); button.textContent = title; button.className = className;
    if (disabledReason) { button.disabled = true; button.title = disabledReason; }
    else button.onclick = () => busy(button, () => action(horse));
    group.append(button);
  }
  function pagingControls() { $('prev').disabled = page === 0; $('next').disabled = page + 1 >= totalPages; }
  async function load() {
    const version = ++loadVersion;
    $('prev').disabled = true; $('next').disabled = true;
    const loading = document.createElement('tr'), cell = document.createElement('td'); cell.colSpan = 6; cell.textContent = 'Đang tải…'; loading.append(cell); $('rows').replaceChildren(loading);
    try {
      const params = new URLSearchParams({ page, size: $('size').value });
      if ($('search').value.trim()) params.set('search', $('search').value.trim());
      if ($('status').value) params.set('status', $('status').value);
      if ($('registrationStatus').value) params.set('registrationStatus', $('registrationStatus').value);
      const data = await api('/api/horses?' + params);
      if (version !== loadVersion) return;
      totalPages = data.totalPages; page = data.page; $('rows').replaceChildren();
      for (const horse of data.items) {
        const row = document.createElement('tr');
        const statusCell = document.createElement('td'); const badge = document.createElement('span'); badge.className = 'pill state-' + registrationOf(horse).toLowerCase(); badge.textContent = registrationLabels[registrationOf(horse)] || registrationOf(horse); statusCell.append(badge);
        if (horse.reviewReason) { const reason = document.createElement('small'); reason.className = 'row-note'; reason.textContent = horse.reviewReason; statusCell.append(reason); }
        for (const value of [horse.id + ' / ' + horse.code, horse.name]) { const td = document.createElement('td'); td.textContent = value; row.append(td); }
        row.append(statusCell);
        for (const value of [horse.lifeStatus + (horse.stallId ? ' · Ô ' + horse.stallId : ''), horse.weightKg ?? '—']) { const td = document.createElement('td'); td.textContent = value; row.append(td); }
        const actions = document.createElement('td'), group = document.createElement('div'); group.className = 'row actions';
        addAction(group, 'Xem', view, horse);
        if (editable(horse)) {
          addAction(group, 'Sửa', edit, horse, 'secondary', uploadLimits ? '' : 'Chưa tải được giới hạn ảnh. Nhấn Tải lại để thử lại.'); addAction(group, 'Xóa', remove, horse, 'danger');
          addAction(group, 'Gửi yêu cầu', submitHorse, horse, '', horse.photoUrl ? '' : 'Hãy mở Sửa và tải ảnh ngựa trước khi gửi.');
        }
        if (isManager() && registrationOf(horse) === 'SUBMITTED') { addAction(group, 'Duyệt / nhập chuồng', openApproval, horse, ''); addAction(group, 'Trả lại', openRejection, horse, 'danger'); }
        actions.append(group); row.append(actions); $('rows').append(row);
      }
      if (!data.items.length) { cell.textContent = 'Không có hồ sơ phù hợp. Bạn có thể đổi bộ lọc hoặc tải lại.'; $('rows').append(loading); }
      $('paging').textContent = data.totalItems + ' hồ sơ · Trang ' + (totalPages ? page + 1 : 0) + '/' + totalPages;
    } catch (error) {
      if (version !== loadVersion) return;
      cell.textContent = 'Không tải được dữ liệu. Nhấn Tải lại để thử lại.'; $('rows').replaceChildren(loading); throw error;
    } finally { if (version === loadVersion) pagingControls(); }
  }
  async function view(horse) {
    const data = await api('/api/horses/' + horse.id); $('detailFields').replaceChildren(); safeImage($('detailPhoto'), data.photoUrl);
    $('detailReview').hidden = !data.reviewReason; $('detailReview').textContent = data.reviewReason ? 'Lý do trả lại: ' + data.reviewReason : '';
    for (const [key, value] of Object.entries(data)) {
      const dt = document.createElement('dt'); dt.textContent = labels[key] || key;
      const dd = document.createElement('dd'); dd.textContent = value === null ? '—' : key === 'registrationStatus' ? (registrationLabels[value] || value) : typeof value === 'boolean' ? (value ? 'Có' : 'Không') : String(value);
      $('detailFields').append(dt, dd);
    }
    $('detailJson').textContent = JSON.stringify(data, null, 2); $('detail').showModal();
  }
  function editorStage() {
    for (const control of form.elements) if (control.name || control === $('horsePhoto') || control === $('sample')) control.disabled = editorBusy || pendingSubmit;
    uploadControls();
    if (!editorBusy) $('save').textContent = pendingSubmit ? 'Thử gửi lại yêu cầu' : autoSubmitOnSave ? 'Thêm và gửi yêu cầu' : 'Lưu thay đổi';
    $('editorHint').textContent = pendingSubmit
      ? 'Hồ sơ và ảnh đã lưu. Các trường tạm khóa trong lúc xác nhận gửi yêu cầu. Nhấn “Thử gửi lại yêu cầu” để tiếp tục trên hồ sơ này.'
      : autoSubmitOnSave
        ? 'Thêm ngựa kèm ảnh sẽ tự động gửi yêu cầu cho quản lý. Sau khi gửi, hồ sơ khóa chỉnh sửa trong thời gian chờ duyệt.'
        : 'Chỉnh sửa bản nháp hoặc hồ sơ bị trả lại của bạn. Sau khi lưu, dùng “Gửi yêu cầu” trong danh sách khi muốn gửi cho quản lý.';
  }
  function openEditor(data = null) {
    if (!isOwner() || (data && !editable(data))) throw new Error('Chỉ chủ ngựa được sửa bản nháp hoặc hồ sơ bị trả lại của mình.');
    requireUploadLimits();
    form.reset(); selectedId = data?.id ?? null; autoSubmitOnSave = !data; pendingSubmit = false; submissionAttempted = false;
    $('formError').textContent = ''; $('editorTitle').textContent = data ? 'Sửa hồ sơ · ' + data.code : 'Thêm ngựa của tôi';
    needsPhoto = !data?.photoUrl; $('horsePhoto').required = needsPhoto;
    $('photoLabel').textContent = needsPhoto ? 'Ảnh ngựa *' : 'Thay ảnh ngựa (tùy chọn)'; previewPhoto(data?.photoUrl);
    for (const name of ['name', 'sex', 'breed', 'birthDate', 'color', 'microchipId', 'registrationNo', 'sireId', 'damId', 'weightKg', 'declaredMedicalHistory']) f(name).value = data?.[name] ?? (name === 'sex' ? 'MALE' : '');
    const today = new Date(); f('birthDate').max = [today.getFullYear(), String(today.getMonth() + 1).padStart(2, '0'), String(today.getDate()).padStart(2, '0')].join('-');
    $('sample').hidden = !!data; editorStage(); $('editor').showModal();
    if (data?.reviewReason) $('formError').textContent = 'Hồ sơ bị trả lại: ' + data.reviewReason;
  }
  async function edit(horse) { openEditor(await api('/api/horses/' + horse.id)); }
  async function remove(horse) {
    if (!editable(horse)) throw new Error('Hồ sơ này không còn được phép xóa.');
    if (!confirm('Xóa bản nháp “' + horse.name + '” (ID ' + horse.id + ')?')) return;
    await api('/api/horses/' + horse.id, 'DELETE'); if ($('rows').children.length === 1 && page > 0) page--;
    notice('Đã xóa hồ sơ ' + horse.code + '.'); await load();
  }
  async function submitHorse(horse) {
    if (!editable(horse)) throw new Error('Chỉ gửi được bản nháp hoặc hồ sơ bị trả lại của bạn.');
    if (!horse.photoUrl) throw new Error('Vui lòng tải ảnh ngựa trước khi gửi yêu cầu.');
    if (!confirm('Gửi hồ sơ “' + horse.name + '” cho quản lý? Hồ sơ sẽ khóa chỉnh sửa trong thời gian chờ duyệt.')) return;
    await api('/api/horses/' + horse.id + '/submit', 'POST'); notice('Đã gửi yêu cầu. Quản lý sẽ duyệt và chọn ô chuồng cho ngựa.'); await load();
  }
  $('create').onclick = () => { try { openEditor(); } catch (error) { notice(error.message, true); } };
  $('sample').onclick = () => { f('name').value = 'Thunder Test'; f('breed').value = 'THOROUGHBRED'; f('sex').value = 'MALE'; f('birthDate').value = '2020-05-15'; f('color').value = 'Brown'; f('sireId').value = ''; f('damId').value = ''; f('weightKg').value = '450.5'; f('microchipId').value = ''; f('registrationNo').value = ''; f('declaredMedicalHistory').value = 'Chưa ghi nhận bệnh.'; };
  async function submitNewHorse() {
    if (submissionAttempted) {
      const current = await api('/api/horses/' + selectedId);
      const status = current?.registrationStatus;
      if (['SUBMITTED', 'APPROVED'].includes(status)) return current;
      if (status === 'REJECTED') {
        autoSubmitOnSave = false; pendingSubmit = false; submissionAttempted = false;
        throw new Error('Hồ sơ đã được quản lý trả lại: ' + (current.reviewReason || 'Hãy xem lại hồ sơ.') + '\nBạn có thể chỉnh sửa, lưu thay đổi và gửi lại bằng nút “Gửi yêu cầu” trong danh sách.');
      }
      if (!editable(current) || !current.photoUrl) throw new Error('Hồ sơ chưa thể gửi. Đóng form và mở lại hồ sơ để kiểm tra trạng thái và ảnh đã lưu.');
    }
    submissionAttempted = true;
    const submitted = await api('/api/horses/' + selectedId + '/submit', 'POST');
    if (!submitted || !['SUBMITTED', 'APPROVED'].includes(submitted.registrationStatus)) throw new Error('Backend chưa xác nhận trạng thái gửi yêu cầu.');
    return submitted;
  }
  form.onsubmit = async event => {
    event.preventDefault(); if (editorBusy) return;
    const body = {}, photo = pendingSubmit ? null : $('horsePhoto').files[0];
    try { requireUploadLimits(); if (!isOwner()) throw new Error('Chỉ chủ ngựa được tạo hồ sơ.'); if (!pendingSubmit && needsPhoto && !photo) throw new Error('Vui lòng chọn ảnh ngựa.'); if (photo) validatePhoto(photo); }
    catch (error) { $('formError').textContent = error.message; return; }
    for (const name of ['name', 'sex', 'breed', 'birthDate', 'color', 'microchipId', 'registrationNo', 'declaredMedicalHistory']) body[name] = f(name).value.trim() || null;
    for (const name of ['sireId', 'damId', 'weightKg']) body[name] = f(name).value === '' ? null : Number(f(name).value);
    body.external = false; body.ownerId = session.user.id; $('formError').textContent = '';
    editorBusy = true; editorStage(); $('save').disabled = true;
    try {
      let data;
      if (!pendingSubmit) {
        const updating = selectedId !== null;
        data = await api('/api/horses' + (updating ? '/' + selectedId : ''), updating ? 'PUT' : 'POST', body);
        selectedId = data.id; $('sample').hidden = true; $('editorTitle').textContent = 'Hồ sơ ID ' + data.id;
        if (photo) {
          $('save').textContent = 'Đang tải ảnh…'; const upload = new FormData(); upload.append('file', photo);
          try { await api('/api/horses/' + selectedId + '/photo', 'PUT', upload); needsPhoto = false; }
          catch (error) { throw new Error('Hồ sơ ID ' + selectedId + ' đã lưu, nhưng ảnh chưa tải thành công. ' + error.message + '\nNhấn lưu để thử lại trên hồ sơ này, không tạo thêm ngựa.'); }
        }
        if (autoSubmitOnSave) { pendingSubmit = true; $('horsePhoto').value = ''; }
      }
      if (autoSubmitOnSave) {
        $('save').textContent = 'Đang gửi yêu cầu…'; data = await submitNewHorse(); pendingSubmit = false;
        notice(data.registrationStatus === 'APPROVED' ? 'Yêu cầu cho ngựa ' + data.name + ' · ID ' + data.id + ' đã được duyệt.' : 'Đã thêm ngựa ' + data.name + ' · ID ' + data.id + ' và gửi yêu cầu cho quản lý. Hồ sơ đang chờ duyệt.');
      } else notice('Đã lưu thay đổi cho ' + data.name + ' · ID ' + data.id + '. Bạn có thể dùng “Gửi yêu cầu” trong danh sách khi sẵn sàng.');
      $('editor').close(); await load();
    } catch (error) {
      const message = pendingSubmit ? 'Hồ sơ ID ' + selectedId + ' và ảnh đã lưu, nhưng chưa xác nhận gửi yêu cầu. ' + error.message + '\nNhấn “Thử gửi lại yêu cầu”; trang sẽ kiểm tra trạng thái và không tạo thêm hồ sơ hoặc tải lại ảnh đã lưu.' : error.message;
      if ($('editor').open) $('formError').textContent = message; else notice(message, true);
    }
    finally { editorBusy = false; editorStage(); }
  };
  async function loadStalls() {
    $('stallId').replaceChildren(new Option('Chọn ô chuồng trống', '')); $('approveSave').disabled = true;
    const stalls = await api('/api/horses/available-stalls');
    for (const stall of stalls) $('stallId').append(new Option(stall.code + ' · ' + stall.areaName + ' (ID ' + stall.id + ')', String(stall.id)));
    if (!stalls.length) throw new Error('Không còn ô chuồng trống. Vui lòng kiểm tra lại chuồng trước khi duyệt.');
    $('approveSave').disabled = false;
  }
  async function openApproval(horse) {
    if (!isManager()) throw new Error('Chỉ quản lý được duyệt hồ sơ.');
    const data = await api('/api/horses/' + horse.id);
    if (registrationOf(data) !== 'SUBMITTED') throw new Error('Hồ sơ không còn ở trạng thái chờ duyệt. Hãy tải lại danh sách.');
    reviewHorseId = data.id; $('approvalError').textContent = ''; $('approvalHorse').textContent = data.code + ' · ' + data.name; $('approval').showModal();
    try { await loadStalls(); } catch (error) { $('approvalError').textContent = error.message; }
  }
  async function openRejection(horse) {
    if (!isManager()) throw new Error('Chỉ quản lý được trả lại hồ sơ.');
    reviewHorseId = horse.id; $('rejectionForm').reset(); $('rejectionError').textContent = ''; $('rejectionHorse').textContent = horse.code + ' · ' + horse.name; $('rejection').showModal();
  }
  $('reloadStalls').onclick = () => busy($('reloadStalls'), async () => { $('approvalError').textContent = ''; await loadStalls(); }, error => { $('approvalError').textContent = error.message; });
  $('approvalForm').onsubmit = async event => {
    event.preventDefault(); if (reviewBusy) return;
    const stallId = Number($('stallId').value);
    if (!isManager() || !Number.isInteger(stallId) || stallId < 1) { $('approvalError').textContent = 'Vui lòng chọn ô chuồng trống.'; return; }
    reviewBusy = true; $('approvalError').textContent = ''; $('approveSave').disabled = true; $('reloadStalls').disabled = true; $('stallId').disabled = true;
    try { const data = await api('/api/horses/' + reviewHorseId + '/approve', 'POST', { stallId }); $('approval').close(); page = 0; notice('Đã duyệt ' + data.name + ' và nhập vào ô chuồng ID ' + data.stallId + '.'); await load(); }
    catch (error) { if ($('approval').open) $('approvalError').textContent = error.message; else notice(error.message, true); }
    finally { reviewBusy = false; $('approveSave').disabled = $('stallId').options.length <= 1; $('reloadStalls').disabled = false; $('stallId').disabled = false; }
  };
  $('rejectionForm').onsubmit = async event => {
    event.preventDefault(); if (reviewBusy) return;
    const reason = $('rejectReason').value.trim();
    if (!isManager() || !reason) { $('rejectionError').textContent = 'Vui lòng nhập lý do trả lại hồ sơ.'; return; }
    reviewBusy = true; $('rejectSave').disabled = true; $('rejectReason').disabled = true; $('rejectionError').textContent = '';
    try { await api('/api/horses/' + reviewHorseId + '/reject', 'POST', { reason }); $('rejection').close(); page = 0; notice('Đã trả lại hồ sơ cho chủ ngựa kèm lý do.'); await load(); }
    catch (error) { if ($('rejection').open) $('rejectionError').textContent = error.message; else notice(error.message, true); }
    finally { reviewBusy = false; $('rejectSave').disabled = false; $('rejectReason').disabled = false; }
  };
  $('searchForm').onsubmit = event => { event.preventDefault(); page = 0; busy(event.submitter || event.currentTarget.querySelector('button'), load); };
  $('refresh').onclick = () => busy($('refresh'), async () => { if (!uploadLimits) { try { await loadUploadLimits(); } catch (error) { notice(error.message, true); } } await load(); });
  async function navigate(delta) { const previous = page; page += delta; try { await load(); } catch (error) { page = previous; pagingControls(); notice(error.message, true); } }
  $('prev').onclick = () => { if (page > 0) navigate(-1); };
  $('next').onclick = () => { if (page + 1 < totalPages) navigate(1); };
  $('logout').onclick = () => busy($('logout'), async () => { await api('/api/auth/logout', 'POST'); clearSession(); location.replace('/login.html'); });
  if (!session?.accessToken || session.mustChangePassword) location.replace('/login.html');
  else (async () => {
    try {
      const user = await api('/api/auth/me');
      if (user.mustChangePassword) { storeSession({ ...session, user, mustChangePassword: true }); location.replace('/login.html'); return; }
      storeSession({ ...session, user }); $('account').textContent = user.fullName + ' · ' + (roleLabels[user.role] || user.role); $('create').hidden = !isOwner();
      if (isManager()) { $('pageTitle').textContent = 'Duyệt hồ sơ và nhập chuồng'; $('listTitle').textContent = 'Yêu cầu từ chủ ngựa'; $('workflowHint').textContent = 'Kiểm tra hồ sơ, chọn ô chuồng trống để duyệt hoặc trả lại kèm lý do. Quản lý không tạo hồ sơ thay chủ ngựa.'; $('registrationStatus').value = 'SUBMITTED'; }
      else if (isOwner()) { $('pageTitle').textContent = 'Ngựa của tôi'; $('workflowHint').textContent = 'Thêm ngựa kèm ảnh sẽ tự động gửi yêu cầu cho quản lý. Bạn chỉ sửa hoặc xóa bản nháp và hồ sơ bị trả lại của mình.'; }
      else $('workflowHint').textContent = 'Tài khoản này được xem hồ sơ. Việc tạo và gửi yêu cầu thuộc chủ ngựa, việc xét duyệt thuộc quản lý.';
      try { await loadUploadLimits(); } catch (error) { notice(error.message, true); }
      await load();
    } catch (error) { notice(error.message, true); }
  })();
  uploadControls();
}
if (location.protocol === 'file:') notice('Hãy mở trang qua backend: http://localhost:8080/login.html.', true);
