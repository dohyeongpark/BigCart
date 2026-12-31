-- =====================================================================
-- 운영 DB 1회 변경 (2026-12-23): 사진이 없던 매장 수집 상품 50개에 사진 주소를 채운다
-- 값은 03_seed_product.sql 과 같다. 코스트코 온라인몰(한국·대만·일본)과 컬리에 있는 같은 상품이나 비슷한 상품 사진이다.
-- 어느 상품 사진을 썼는지는 scripts/seed/products.csv 의 note 열에 적었다.
-- 카탈로그 내용이 바뀌므로 catalog_version 도 1 올린다(운영 버전은 서버가 매일 올릴 수 있어 지금 값에서 1 올린다).
-- 실행(VM): docker compose -f compose.prod.yaml --env-file /srv/bigcart/.env exec -T mysql \
--             sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" bigcart' < db-migration/2026-12-23_product_image_fill.sql
-- 서버 배포와 순서 상관없다. 여러 번 실행해도 결과가 같다(사진이 이미 있으면 버전도 올리지 않는다).
-- =====================================================================

SET NAMES utf8mb4;

UPDATE app_setting
   SET setting_value = CAST(setting_value AS UNSIGNED) + 1
 WHERE setting_key = 'catalog_version'
   AND EXISTS (SELECT 1 FROM product WHERE id = 71 AND image IS NULL);

UPDATE product SET image = 'https://www.costco.co.kr/medias/sys_master/images/hd5/h2a/260236184944670.jpg' WHERE id = 71 AND image IS NULL;
UPDATE product SET image = 'https://www.costco.co.kr/medias/sys_master/images/hc9/hb1/224504313151518.jpg' WHERE id = 260 AND image IS NULL;
UPDATE product SET image = 'https://img-cf.kurly.com/shop/data/goods/1648206429954l0.jpeg' WHERE id = 344 AND image IS NULL;
UPDATE product SET image = 'https://product-image.kurly.com/product/image/4bc5fbad-5694-4c89-bac6-a227fec402a6.jpeg' WHERE id = 345 AND image IS NULL;
UPDATE product SET image = 'https://product-image.kurly.com/product/image/b259787b-4909-4bc1-93bd-526cd7b8961c.jpg' WHERE id = 347 AND image IS NULL;
UPDATE product SET image = 'https://www.costco.com.tw/medias/sys_master/images/hda/h3f/11184957620254.jpg' WHERE id = 350 AND image IS NULL;
UPDATE product SET image = 'https://www.costco.co.jp/medias/sys_master/images/hf2/h87/402828518916126.jpg' WHERE id = 351 AND image IS NULL;
UPDATE product SET image = 'https://www.costco.co.kr/medias/sys_master/images/he2/h19/222043711471646.jpg' WHERE id = 352 AND image IS NULL;
UPDATE product SET image = 'https://product-image.kurly.com/product/image/2deb7d84-d94d-4504-9972-8d3075ddf6e9.jpg' WHERE id = 356 AND image IS NULL;
UPDATE product SET image = 'https://www.costco.co.kr/medias/sys_master/images/he4/h68/521819613069342.jpg' WHERE id = 358 AND image IS NULL;
UPDATE product SET image = 'https://product-image.kurly.com/product/image/bc323326-097e-4e98-9cee-982b90a047d9.jpg' WHERE id = 359 AND image IS NULL;
UPDATE product SET image = 'https://product-image.kurly.com/product/image/faa7f5dc-3f71-4211-a199-ed40d03c2aab.jpg' WHERE id = 360 AND image IS NULL;
UPDATE product SET image = 'https://product-image.kurly.com/product/image/c96cc3ce-9e37-4d2c-9bc9-b8ebc5a016cc.jpg' WHERE id = 361 AND image IS NULL;
UPDATE product SET image = 'https://img-cf.kurly.com/shop/data/goods/1582867405405l0.jpg' WHERE id = 363 AND image IS NULL;
UPDATE product SET image = 'https://img-cf.kurly.com/shop/data/goods/1637924571191l0.jpeg' WHERE id = 364 AND image IS NULL;
UPDATE product SET image = 'https://www.costco.co.kr/medias/sys_master/images/hbc/h46/102272103809054.jpg' WHERE id = 365 AND image IS NULL;
UPDATE product SET image = 'https://www.costco.co.kr/medias/sys_master/images/hba/h16/316049068752926.jpg' WHERE id = 366 AND image IS NULL;
UPDATE product SET image = 'https://www.costco.co.kr/medias/sys_master/images/ha0/h46/139310418264094.jpg' WHERE id = 367 AND image IS NULL;
UPDATE product SET image = 'https://www.costco.co.kr/medias/sys_master/images/h26/hd0/139444067172382.jpg' WHERE id = 368 AND image IS NULL;
UPDATE product SET image = 'https://product-image.kurly.com/product/image/e6be4634-87e1-4b41-9ee8-0bad8c1e0a32.jpg' WHERE id = 369 AND image IS NULL;
UPDATE product SET image = 'https://www.costco.com.tw/medias/sys_master/images/h64/hea/363705028706334.jpg' WHERE id = 370 AND image IS NULL;
UPDATE product SET image = 'https://www.costco.com.tw/medias/sys_master/images/hca/h29/363705029296158.jpg' WHERE id = 371 AND image IS NULL;
UPDATE product SET image = 'https://www.costco.co.kr/medias/sys_master/images/hb9/h40/434782947115038.jpg' WHERE id = 372 AND image IS NULL;
UPDATE product SET image = 'https://www.costco.com.tw/medias/sys_master/images/ha2/h07/363705042632734.jpg' WHERE id = 373 AND image IS NULL;
UPDATE product SET image = 'https://product-image.kurly.com/product/image/7b32b174-882d-47da-b2ad-eb5db2d6a501.jpg' WHERE id = 374 AND image IS NULL;
UPDATE product SET image = 'https://www.costco.com.tw/medias/sys_master/images/hcb/h0c/539398881116190.jpg' WHERE id = 375 AND image IS NULL;
UPDATE product SET image = 'https://www.costco.com.tw/medias/sys_master/images/hcb/h25/208447579815966.jpg' WHERE id = 376 AND image IS NULL;
UPDATE product SET image = 'https://www.costco.com.tw/medias/sys_master/images/hb3/h90/349174750773278.jpg' WHERE id = 377 AND image IS NULL;
UPDATE product SET image = 'https://product-image.kurly.com/product/image/798b32f8-9456-46f1-8d38-cc0c9637c742.jpg' WHERE id = 378 AND image IS NULL;
UPDATE product SET image = 'https://www.costco.com.tw/medias/sys_master/images/hf1/hce/379074512420894.jpg' WHERE id = 379 AND image IS NULL;
UPDATE product SET image = 'https://www.costco.com.tw/medias/sys_master/images/hf1/hce/379074512420894.jpg' WHERE id = 380 AND image IS NULL;
UPDATE product SET image = 'https://img-cf.kurly.com/shop/data/goods/1619499772535l0.jpg' WHERE id = 381 AND image IS NULL;
UPDATE product SET image = 'https://www.costco.co.kr/medias/sys_master/images/hbe/h78/438439128399902.jpg' WHERE id = 382 AND image IS NULL;
UPDATE product SET image = 'https://www.costco.com.tw/medias/sys_master/images/h1c/h3f/453636404084766.jpg' WHERE id = 383 AND image IS NULL;
UPDATE product SET image = 'https://img-cf.kurly.com/shop/data/goods/1656402995207l0.jpg' WHERE id = 384 AND image IS NULL;
UPDATE product SET image = 'https://product-image.kurly.com/product/image/a2a89fb0-4bcd-4b44-bd36-541b1498f86e.jpg' WHERE id = 385 AND image IS NULL;
UPDATE product SET image = 'https://product-image.kurly.com/product/image/4a10c807-6d38-4dd8-abc2-b3f69f961f9c.jpg' WHERE id = 386 AND image IS NULL;
UPDATE product SET image = 'https://product-image.kurly.com/product/image/706ae83b-8c51-49ef-bdf6-dea4025b2f4f.jpg' WHERE id = 387 AND image IS NULL;
UPDATE product SET image = 'https://www.costco.co.kr/medias/sys_master/images/hc3/h4f/490127290105886.jpg' WHERE id = 388 AND image IS NULL;
UPDATE product SET image = 'https://img-cf.kurly.com/shop/data/goods/1637807423625l0.jpeg' WHERE id = 390 AND image IS NULL;
UPDATE product SET image = 'https://img-cf.kurly.com/shop/data/goods/1623140039964l0.jpg' WHERE id = 406 AND image IS NULL;
UPDATE product SET image = 'https://product-image.kurly.com/product/image/bf093e23-cd3b-4aa8-8b67-3583ea8424fb.jpg' WHERE id = 407 AND image IS NULL;
UPDATE product SET image = 'https://www.costco.com.tw/medias/sys_master/images/h84/he1/11133469491230.jpg' WHERE id = 408 AND image IS NULL;
UPDATE product SET image = 'https://product-image.kurly.com/product/image/65958d6e-65dc-43d4-9ced-dde1c027166d.jpg' WHERE id = 409 AND image IS NULL;
UPDATE product SET image = 'https://img-cf.kurly.com/shop/data/goods/1536137755671l0.jpg' WHERE id = 410 AND image IS NULL;
UPDATE product SET image = 'https://www.costco.com.tw/medias/sys_master/images/h6f/h16/132201736929310.jpg' WHERE id = 411 AND image IS NULL;
UPDATE product SET image = 'https://www.costco.co.kr/medias/sys_master/images/h0b/hb1/361942541271070.jpg' WHERE id = 412 AND image IS NULL;
UPDATE product SET image = 'https://www.costco.co.kr/medias/sys_master/images/h2d/h3a/435552384745502.jpg' WHERE id = 413 AND image IS NULL;
UPDATE product SET image = 'https://www.costco.co.kr/medias/sys_master/images/he4/h4c/520143371075614.jpg' WHERE id = 414 AND image IS NULL;
UPDATE product SET image = 'https://www.costco.com.tw/medias/sys_master/images/hb0/had/363705041125406.jpg' WHERE id = 415 AND image IS NULL;
