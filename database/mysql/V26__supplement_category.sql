-- Vật tư có thêm nhóm SUPPLEMENT (thực phẩm bổ sung: điện giải, dầu, khoáng...) đưa được vào khẩu phần.
ALTER TABLE supplies DROP CHECK ck_supplies_1;
ALTER TABLE supplies
    ADD CONSTRAINT ck_supplies_1 CHECK (category IN ('FEED','SUPPLEMENT','MEDICINE','TOOL'));

UPDATE supplies SET category = 'SUPPLEMENT' WHERE code = 'FEED-ELEC' AND category = 'FEED';
