-- Trả thực phẩm bổ sung về nhóm thức ăn rồi bỏ SUPPLEMENT khỏi CHECK.
UPDATE supplies SET category = 'FEED' WHERE category = 'SUPPLEMENT';

ALTER TABLE supplies DROP CHECK ck_supplies_1;
ALTER TABLE supplies
    ADD CONSTRAINT ck_supplies_1 CHECK (category IN ('FEED','MEDICINE','TOOL'));
