DELETE FROM test__comp_key_test.ck__label
  WHERE field_path_ = '/shipments/S/2/label';
DELETE FROM test__comp_key_test.ck__parcel
  WHERE tracking_id = UUID_TO_BIN('22222222-2222-2222-2222-222222222222') AND field_path_ = '/shipments/S/2/parcels';
DELETE FROM test__comp_key_test.ck__label
  WHERE field_path_ = '/shipments/S/1/label';
DELETE FROM test__comp_key_test.ck__parcel
  WHERE tracking_id = UUID_TO_BIN('11111111-1111-1111-1111-111111111111') AND field_path_ = '/shipments/S/1/parcels';
DELETE FROM test__comp_key_test.ck__label
  WHERE field_path_ = '/primary_shipment/label';
DELETE FROM test__comp_key_test.ck__parcel
  WHERE tracking_id = UUID_TO_BIN('33333333-3333-3333-3333-333333333333') AND field_path_ = '/primary_shipment/parcels';
DELETE FROM test__comp_key_test.ck__warehouse
  WHERE id__code = 'WH-1' AND field_path_ = '/warehouses';