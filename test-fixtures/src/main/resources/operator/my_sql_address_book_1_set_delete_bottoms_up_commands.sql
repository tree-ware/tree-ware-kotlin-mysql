UPDATE test__address_book.main__address_book_person
  SET self__id = NULL
  WHERE id = UUID_TO_BIN('cc477201-48ec-4367-83a4-7fdbd92f8a6f') AND field_path_ = '/person';
UPDATE test__address_book.main__address_book_person
  SET self__id = NULL
  WHERE id = UUID_TO_BIN('a8aacf55-7810-4b43-afe5-4344f25435fd') AND field_path_ = '/person';
UPDATE test__address_book.main__address_book_person
  SET self__id = NULL
  WHERE id = UUID_TO_BIN('ec983c56-320f-4d66-9dde-f180e8ac3807') AND field_path_ = '/person';
UPDATE test__address_book.city__city_info
  SET self__name = NULL, self__state = NULL, self__country = NULL, self2__name = NULL, self2__state = NULL, self2__country = NULL
  WHERE name = 'New York City' AND state = 'New York' AND country = 'United States of America' AND field_path_ = '/city_info';
UPDATE test__address_book.city__city_info
  SET self__name = NULL, self__state = NULL, self__country = NULL, self2__name = NULL, self2__state = NULL, self2__country = NULL
  WHERE name = 'Albany' AND state = 'New York' AND country = 'United States of America' AND field_path_ = '/city_info';
UPDATE test__address_book.city__city_info
  SET self__name = NULL, self__state = NULL, self__country = NULL, self2__name = NULL, self2__state = NULL, self2__country = NULL
  WHERE name = 'Princeton' AND state = 'New Jersey' AND country = 'United States of America' AND field_path_ = '/city_info';
UPDATE test__address_book.city__city_info
  SET self__name = NULL, self__state = NULL, self__country = NULL, self2__name = NULL, self2__state = NULL, self2__country = NULL
  WHERE name = 'San Francisco' AND state = 'California' AND country = 'United States of America' AND field_path_ = '/city_info';
DELETE FROM test__address_book.main__advanced_settings WHERE field_path_ LIKE '/settings/%' ESCAPE '\\';
DELETE FROM test__address_book.main__address_book_relation WHERE field_path_ LIKE '/person/cc477201-48ec-4367-83a4-7fdbd92f8a6f/%' ESCAPE '\\';
DELETE FROM test__address_book.crypto__password WHERE field_path_ LIKE '/person/cc477201-48ec-4367-83a4-7fdbd92f8a6f/%' ESCAPE '\\';
DELETE FROM test__address_book.crypto__secret WHERE field_path_ LIKE '/person/cc477201-48ec-4367-83a4-7fdbd92f8a6f/%' ESCAPE '\\';
DELETE FROM test__address_book.keyless__keyless_child WHERE field_path_ LIKE '/person/cc477201-48ec-4367-83a4-7fdbd92f8a6f/%' ESCAPE '\\';
DELETE FROM test__address_book.keyless__keyed_child WHERE field_path_ LIKE '/person/cc477201-48ec-4367-83a4-7fdbd92f8a6f/%' ESCAPE '\\';
DELETE FROM test__address_book.keyless__keyless WHERE field_path_ LIKE '/person/cc477201-48ec-4367-83a4-7fdbd92f8a6f/%' ESCAPE '\\';
DELETE FROM test__address_book.main__address_book_relation WHERE field_path_ LIKE '/person/a8aacf55-7810-4b43-afe5-4344f25435fd/%' ESCAPE '\\';
DELETE FROM test__address_book.crypto__password WHERE field_path_ LIKE '/person/a8aacf55-7810-4b43-afe5-4344f25435fd/%' ESCAPE '\\';
DELETE FROM test__address_book.crypto__secret WHERE field_path_ LIKE '/person/a8aacf55-7810-4b43-afe5-4344f25435fd/%' ESCAPE '\\';
DELETE FROM test__address_book.keyless__keyless_child WHERE field_path_ LIKE '/person/a8aacf55-7810-4b43-afe5-4344f25435fd/%' ESCAPE '\\';
DELETE FROM test__address_book.keyless__keyed_child WHERE field_path_ LIKE '/person/a8aacf55-7810-4b43-afe5-4344f25435fd/%' ESCAPE '\\';
DELETE FROM test__address_book.keyless__keyless WHERE field_path_ LIKE '/person/a8aacf55-7810-4b43-afe5-4344f25435fd/%' ESCAPE '\\';
DELETE FROM test__address_book.main__address_book_relation WHERE field_path_ LIKE '/person/ec983c56-320f-4d66-9dde-f180e8ac3807/%' ESCAPE '\\';
DELETE FROM test__address_book.crypto__password WHERE field_path_ LIKE '/person/ec983c56-320f-4d66-9dde-f180e8ac3807/%' ESCAPE '\\';
DELETE FROM test__address_book.crypto__secret WHERE field_path_ LIKE '/person/ec983c56-320f-4d66-9dde-f180e8ac3807/%' ESCAPE '\\';
DELETE FROM test__address_book.keyless__keyless_child WHERE field_path_ LIKE '/person/ec983c56-320f-4d66-9dde-f180e8ac3807/%' ESCAPE '\\';
DELETE FROM test__address_book.keyless__keyed_child WHERE field_path_ LIKE '/person/ec983c56-320f-4d66-9dde-f180e8ac3807/%' ESCAPE '\\';
DELETE FROM test__address_book.keyless__keyless WHERE field_path_ LIKE '/person/ec983c56-320f-4d66-9dde-f180e8ac3807/%' ESCAPE '\\';
DELETE FROM test__address_book.main__address_book_relation WHERE field_path_ LIKE '/groups/ca0a22e8-c300-4347-91b0-167a5f6f4f9a/%' ESCAPE '\\';
DELETE FROM test__address_book.crypto__password WHERE field_path_ LIKE '/groups/ca0a22e8-c300-4347-91b0-167a5f6f4f9a/%' ESCAPE '\\';
DELETE FROM test__address_book.crypto__secret WHERE field_path_ LIKE '/groups/ca0a22e8-c300-4347-91b0-167a5f6f4f9a/%' ESCAPE '\\';
DELETE FROM test__address_book.keyless__keyless_child WHERE field_path_ LIKE '/groups/ca0a22e8-c300-4347-91b0-167a5f6f4f9a/%' ESCAPE '\\';
DELETE FROM test__address_book.keyless__keyed_child WHERE field_path_ LIKE '/groups/ca0a22e8-c300-4347-91b0-167a5f6f4f9a/%' ESCAPE '\\';
DELETE FROM test__address_book.keyless__keyless WHERE field_path_ LIKE '/groups/ca0a22e8-c300-4347-91b0-167a5f6f4f9a/%' ESCAPE '\\';
DELETE FROM test__address_book.main__address_book_person WHERE field_path_ LIKE '/groups/ca0a22e8-c300-4347-91b0-167a5f6f4f9a/%' ESCAPE '\\';
DELETE FROM test__address_book.main__person_group WHERE field_path_ LIKE '/groups/ca0a22e8-c300-4347-91b0-167a5f6f4f9a/%' ESCAPE '\\';
DELETE FROM test__address_book.main__address_book_relation WHERE field_path_ LIKE '/groups/ad9aaea8-30fe-45ed-93ef-bd368da0c756/%' ESCAPE '\\';
DELETE FROM test__address_book.crypto__password WHERE field_path_ LIKE '/groups/ad9aaea8-30fe-45ed-93ef-bd368da0c756/%' ESCAPE '\\';
DELETE FROM test__address_book.crypto__secret WHERE field_path_ LIKE '/groups/ad9aaea8-30fe-45ed-93ef-bd368da0c756/%' ESCAPE '\\';
DELETE FROM test__address_book.keyless__keyless_child WHERE field_path_ LIKE '/groups/ad9aaea8-30fe-45ed-93ef-bd368da0c756/%' ESCAPE '\\';
DELETE FROM test__address_book.keyless__keyed_child WHERE field_path_ LIKE '/groups/ad9aaea8-30fe-45ed-93ef-bd368da0c756/%' ESCAPE '\\';
DELETE FROM test__address_book.keyless__keyless WHERE field_path_ LIKE '/groups/ad9aaea8-30fe-45ed-93ef-bd368da0c756/%' ESCAPE '\\';
DELETE FROM test__address_book.main__address_book_person WHERE field_path_ LIKE '/groups/ad9aaea8-30fe-45ed-93ef-bd368da0c756/%' ESCAPE '\\';
DELETE FROM test__address_book.main__person_group WHERE field_path_ LIKE '/groups/ad9aaea8-30fe-45ed-93ef-bd368da0c756/%' ESCAPE '\\';
DELETE FROM test__address_book.keyless__keyless_child WHERE field_path_ LIKE '/city\_info/New York City/New York/United States of America/%' ESCAPE '\\';
DELETE FROM test__address_book.keyless__keyed_child WHERE field_path_ LIKE '/city\_info/New York City/New York/United States of America/%' ESCAPE '\\';
DELETE FROM test__address_book.keyless__keyless WHERE field_path_ LIKE '/city\_info/New York City/New York/United States of America/%' ESCAPE '\\';
DELETE FROM test__address_book.keyless__keyless_child WHERE field_path_ LIKE '/city\_info/Albany/New York/United States of America/%' ESCAPE '\\';
DELETE FROM test__address_book.keyless__keyed_child WHERE field_path_ LIKE '/city\_info/Albany/New York/United States of America/%' ESCAPE '\\';
DELETE FROM test__address_book.keyless__keyless WHERE field_path_ LIKE '/city\_info/Albany/New York/United States of America/%' ESCAPE '\\';
DELETE FROM test__address_book.keyless__keyless_child WHERE field_path_ LIKE '/city\_info/Princeton/New Jersey/United States of America/%' ESCAPE '\\';
DELETE FROM test__address_book.keyless__keyed_child WHERE field_path_ LIKE '/city\_info/Princeton/New Jersey/United States of America/%' ESCAPE '\\';
DELETE FROM test__address_book.keyless__keyless WHERE field_path_ LIKE '/city\_info/Princeton/New Jersey/United States of America/%' ESCAPE '\\';
DELETE FROM test__address_book.keyless__keyless_child WHERE field_path_ LIKE '/city\_info/San Francisco/California/United States of America/%' ESCAPE '\\';
DELETE FROM test__address_book.keyless__keyed_child WHERE field_path_ LIKE '/city\_info/San Francisco/California/United States of America/%' ESCAPE '\\';
DELETE FROM test__address_book.keyless__keyless WHERE field_path_ LIKE '/city\_info/San Francisco/California/United States of America/%' ESCAPE '\\';
DELETE FROM test__address_book.city__city_info
  WHERE name = 'San Francisco' AND state = 'California' AND country = 'United States of America' AND field_path_ = '/city_info';
DELETE FROM test__address_book.city__city_info
  WHERE name = 'Princeton' AND state = 'New Jersey' AND country = 'United States of America' AND field_path_ = '/city_info';
DELETE FROM test__address_book.city__city_info
  WHERE name = 'Albany' AND state = 'New York' AND country = 'United States of America' AND field_path_ = '/city_info';
DELETE FROM test__address_book.city__city_info
  WHERE name = 'New York City' AND state = 'New York' AND country = 'United States of America' AND field_path_ = '/city_info';
DELETE FROM test__address_book.main__person_group
  WHERE id = UUID_TO_BIN('ad9aaea8-30fe-45ed-93ef-bd368da0c756') AND field_path_ = '/groups';
DELETE FROM test__address_book.main__person_group
  WHERE id = UUID_TO_BIN('ca0a22e8-c300-4347-91b0-167a5f6f4f9a') AND field_path_ = '/groups';
DELETE FROM test__address_book.main__address_book_person
  WHERE id = UUID_TO_BIN('ec983c56-320f-4d66-9dde-f180e8ac3807') AND field_path_ = '/person';
DELETE FROM test__address_book.main__address_book_person
  WHERE id = UUID_TO_BIN('a8aacf55-7810-4b43-afe5-4344f25435fd') AND field_path_ = '/person';
DELETE FROM test__address_book.main__address_book_person
  WHERE id = UUID_TO_BIN('cc477201-48ec-4367-83a4-7fdbd92f8a6f') AND field_path_ = '/person';
DELETE FROM test__address_book.main__address_book_settings
  WHERE field_path_ = '/settings';