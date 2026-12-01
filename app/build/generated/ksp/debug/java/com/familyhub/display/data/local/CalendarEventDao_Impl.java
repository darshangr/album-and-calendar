package com.familyhub.display.data.local;

import android.database.Cursor;
import android.os.CancellationSignal;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.CoroutinesRoom;
import androidx.room.EntityDeletionOrUpdateAdapter;
import androidx.room.EntityInsertionAdapter;
import androidx.room.RoomDatabase;
import androidx.room.RoomSQLiteQuery;
import androidx.room.SharedSQLiteStatement;
import androidx.room.util.CursorUtil;
import androidx.room.util.DBUtil;
import androidx.sqlite.db.SupportSQLiteStatement;
import java.lang.Class;
import java.lang.Exception;
import java.lang.Integer;
import java.lang.Long;
import java.lang.Object;
import java.lang.Override;
import java.lang.String;
import java.lang.SuppressWarnings;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import javax.annotation.processing.Generated;
import kotlin.Unit;
import kotlin.coroutines.Continuation;
import kotlinx.coroutines.flow.Flow;

@Generated("androidx.room.RoomProcessor")
@SuppressWarnings({"unchecked", "deprecation"})
public final class CalendarEventDao_Impl implements CalendarEventDao {
  private final RoomDatabase __db;

  private final EntityInsertionAdapter<CalendarEventEntity> __insertionAdapterOfCalendarEventEntity;

  private final EntityDeletionOrUpdateAdapter<CalendarEventEntity> __updateAdapterOfCalendarEventEntity;

  private final SharedSQLiteStatement __preparedStmtOfDeleteById;

  private final SharedSQLiteStatement __preparedStmtOfDeleteCloudEvents;

  private final SharedSQLiteStatement __preparedStmtOfDeleteGoogleEvents;

  private final SharedSQLiteStatement __preparedStmtOfDeleteIcsEvents;

  public CalendarEventDao_Impl(@NonNull final RoomDatabase __db) {
    this.__db = __db;
    this.__insertionAdapterOfCalendarEventEntity = new EntityInsertionAdapter<CalendarEventEntity>(__db) {
      @Override
      @NonNull
      protected String createQuery() {
        return "INSERT OR REPLACE INTO `calendar_events` (`id`,`title`,`notes`,`type`,`startEpochMillis`,`endEpochMillis`,`allDay`,`recurrence`,`source`,`remoteId`,`colorArgb`,`memberId`,`excludedDates`) VALUES (nullif(?, 0),?,?,?,?,?,?,?,?,?,?,?,?)";
      }

      @Override
      protected void bind(@NonNull final SupportSQLiteStatement statement,
          @NonNull final CalendarEventEntity entity) {
        statement.bindLong(1, entity.getId());
        statement.bindString(2, entity.getTitle());
        statement.bindString(3, entity.getNotes());
        statement.bindString(4, entity.getType());
        statement.bindLong(5, entity.getStartEpochMillis());
        if (entity.getEndEpochMillis() == null) {
          statement.bindNull(6);
        } else {
          statement.bindLong(6, entity.getEndEpochMillis());
        }
        final int _tmp = entity.getAllDay() ? 1 : 0;
        statement.bindLong(7, _tmp);
        statement.bindString(8, entity.getRecurrence());
        statement.bindString(9, entity.getSource());
        if (entity.getRemoteId() == null) {
          statement.bindNull(10);
        } else {
          statement.bindString(10, entity.getRemoteId());
        }
        if (entity.getColorArgb() == null) {
          statement.bindNull(11);
        } else {
          statement.bindLong(11, entity.getColorArgb());
        }
        if (entity.getMemberId() == null) {
          statement.bindNull(12);
        } else {
          statement.bindLong(12, entity.getMemberId());
        }
        statement.bindString(13, entity.getExcludedDates());
      }
    };
    this.__updateAdapterOfCalendarEventEntity = new EntityDeletionOrUpdateAdapter<CalendarEventEntity>(__db) {
      @Override
      @NonNull
      protected String createQuery() {
        return "UPDATE OR ABORT `calendar_events` SET `id` = ?,`title` = ?,`notes` = ?,`type` = ?,`startEpochMillis` = ?,`endEpochMillis` = ?,`allDay` = ?,`recurrence` = ?,`source` = ?,`remoteId` = ?,`colorArgb` = ?,`memberId` = ?,`excludedDates` = ? WHERE `id` = ?";
      }

      @Override
      protected void bind(@NonNull final SupportSQLiteStatement statement,
          @NonNull final CalendarEventEntity entity) {
        statement.bindLong(1, entity.getId());
        statement.bindString(2, entity.getTitle());
        statement.bindString(3, entity.getNotes());
        statement.bindString(4, entity.getType());
        statement.bindLong(5, entity.getStartEpochMillis());
        if (entity.getEndEpochMillis() == null) {
          statement.bindNull(6);
        } else {
          statement.bindLong(6, entity.getEndEpochMillis());
        }
        final int _tmp = entity.getAllDay() ? 1 : 0;
        statement.bindLong(7, _tmp);
        statement.bindString(8, entity.getRecurrence());
        statement.bindString(9, entity.getSource());
        if (entity.getRemoteId() == null) {
          statement.bindNull(10);
        } else {
          statement.bindString(10, entity.getRemoteId());
        }
        if (entity.getColorArgb() == null) {
          statement.bindNull(11);
        } else {
          statement.bindLong(11, entity.getColorArgb());
        }
        if (entity.getMemberId() == null) {
          statement.bindNull(12);
        } else {
          statement.bindLong(12, entity.getMemberId());
        }
        statement.bindString(13, entity.getExcludedDates());
        statement.bindLong(14, entity.getId());
      }
    };
    this.__preparedStmtOfDeleteById = new SharedSQLiteStatement(__db) {
      @Override
      @NonNull
      public String createQuery() {
        final String _query = "DELETE FROM calendar_events WHERE id = ?";
        return _query;
      }
    };
    this.__preparedStmtOfDeleteCloudEvents = new SharedSQLiteStatement(__db) {
      @Override
      @NonNull
      public String createQuery() {
        final String _query = "DELETE FROM calendar_events WHERE source = 'CLOUD'";
        return _query;
      }
    };
    this.__preparedStmtOfDeleteGoogleEvents = new SharedSQLiteStatement(__db) {
      @Override
      @NonNull
      public String createQuery() {
        final String _query = "DELETE FROM calendar_events WHERE source = 'GOOGLE'";
        return _query;
      }
    };
    this.__preparedStmtOfDeleteIcsEvents = new SharedSQLiteStatement(__db) {
      @Override
      @NonNull
      public String createQuery() {
        final String _query = "DELETE FROM calendar_events WHERE source = 'ICS'";
        return _query;
      }
    };
  }

  @Override
  public Object insert(final CalendarEventEntity entity,
      final Continuation<? super Long> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Long>() {
      @Override
      @NonNull
      public Long call() throws Exception {
        __db.beginTransaction();
        try {
          final Long _result = __insertionAdapterOfCalendarEventEntity.insertAndReturnId(entity);
          __db.setTransactionSuccessful();
          return _result;
        } finally {
          __db.endTransaction();
        }
      }
    }, $completion);
  }

  @Override
  public Object insertAll(final List<CalendarEventEntity> entities,
      final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        __db.beginTransaction();
        try {
          __insertionAdapterOfCalendarEventEntity.insert(entities);
          __db.setTransactionSuccessful();
          return Unit.INSTANCE;
        } finally {
          __db.endTransaction();
        }
      }
    }, $completion);
  }

  @Override
  public Object update(final CalendarEventEntity entity,
      final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        __db.beginTransaction();
        try {
          __updateAdapterOfCalendarEventEntity.handle(entity);
          __db.setTransactionSuccessful();
          return Unit.INSTANCE;
        } finally {
          __db.endTransaction();
        }
      }
    }, $completion);
  }

  @Override
  public Object deleteById(final long id, final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        final SupportSQLiteStatement _stmt = __preparedStmtOfDeleteById.acquire();
        int _argIndex = 1;
        _stmt.bindLong(_argIndex, id);
        try {
          __db.beginTransaction();
          try {
            _stmt.executeUpdateDelete();
            __db.setTransactionSuccessful();
            return Unit.INSTANCE;
          } finally {
            __db.endTransaction();
          }
        } finally {
          __preparedStmtOfDeleteById.release(_stmt);
        }
      }
    }, $completion);
  }

  @Override
  public Object deleteCloudEvents(final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        final SupportSQLiteStatement _stmt = __preparedStmtOfDeleteCloudEvents.acquire();
        try {
          __db.beginTransaction();
          try {
            _stmt.executeUpdateDelete();
            __db.setTransactionSuccessful();
            return Unit.INSTANCE;
          } finally {
            __db.endTransaction();
          }
        } finally {
          __preparedStmtOfDeleteCloudEvents.release(_stmt);
        }
      }
    }, $completion);
  }

  @Override
  public Object deleteGoogleEvents(final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        final SupportSQLiteStatement _stmt = __preparedStmtOfDeleteGoogleEvents.acquire();
        try {
          __db.beginTransaction();
          try {
            _stmt.executeUpdateDelete();
            __db.setTransactionSuccessful();
            return Unit.INSTANCE;
          } finally {
            __db.endTransaction();
          }
        } finally {
          __preparedStmtOfDeleteGoogleEvents.release(_stmt);
        }
      }
    }, $completion);
  }

  @Override
  public Object deleteIcsEvents(final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        final SupportSQLiteStatement _stmt = __preparedStmtOfDeleteIcsEvents.acquire();
        try {
          __db.beginTransaction();
          try {
            _stmt.executeUpdateDelete();
            __db.setTransactionSuccessful();
            return Unit.INSTANCE;
          } finally {
            __db.endTransaction();
          }
        } finally {
          __preparedStmtOfDeleteIcsEvents.release(_stmt);
        }
      }
    }, $completion);
  }

  @Override
  public Flow<List<CalendarEventEntity>> observeAll() {
    final String _sql = "SELECT * FROM calendar_events ORDER BY startEpochMillis ASC";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 0);
    return CoroutinesRoom.createFlow(__db, false, new String[] {"calendar_events"}, new Callable<List<CalendarEventEntity>>() {
      @Override
      @NonNull
      public List<CalendarEventEntity> call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfId = CursorUtil.getColumnIndexOrThrow(_cursor, "id");
          final int _cursorIndexOfTitle = CursorUtil.getColumnIndexOrThrow(_cursor, "title");
          final int _cursorIndexOfNotes = CursorUtil.getColumnIndexOrThrow(_cursor, "notes");
          final int _cursorIndexOfType = CursorUtil.getColumnIndexOrThrow(_cursor, "type");
          final int _cursorIndexOfStartEpochMillis = CursorUtil.getColumnIndexOrThrow(_cursor, "startEpochMillis");
          final int _cursorIndexOfEndEpochMillis = CursorUtil.getColumnIndexOrThrow(_cursor, "endEpochMillis");
          final int _cursorIndexOfAllDay = CursorUtil.getColumnIndexOrThrow(_cursor, "allDay");
          final int _cursorIndexOfRecurrence = CursorUtil.getColumnIndexOrThrow(_cursor, "recurrence");
          final int _cursorIndexOfSource = CursorUtil.getColumnIndexOrThrow(_cursor, "source");
          final int _cursorIndexOfRemoteId = CursorUtil.getColumnIndexOrThrow(_cursor, "remoteId");
          final int _cursorIndexOfColorArgb = CursorUtil.getColumnIndexOrThrow(_cursor, "colorArgb");
          final int _cursorIndexOfMemberId = CursorUtil.getColumnIndexOrThrow(_cursor, "memberId");
          final int _cursorIndexOfExcludedDates = CursorUtil.getColumnIndexOrThrow(_cursor, "excludedDates");
          final List<CalendarEventEntity> _result = new ArrayList<CalendarEventEntity>(_cursor.getCount());
          while (_cursor.moveToNext()) {
            final CalendarEventEntity _item;
            final long _tmpId;
            _tmpId = _cursor.getLong(_cursorIndexOfId);
            final String _tmpTitle;
            _tmpTitle = _cursor.getString(_cursorIndexOfTitle);
            final String _tmpNotes;
            _tmpNotes = _cursor.getString(_cursorIndexOfNotes);
            final String _tmpType;
            _tmpType = _cursor.getString(_cursorIndexOfType);
            final long _tmpStartEpochMillis;
            _tmpStartEpochMillis = _cursor.getLong(_cursorIndexOfStartEpochMillis);
            final Long _tmpEndEpochMillis;
            if (_cursor.isNull(_cursorIndexOfEndEpochMillis)) {
              _tmpEndEpochMillis = null;
            } else {
              _tmpEndEpochMillis = _cursor.getLong(_cursorIndexOfEndEpochMillis);
            }
            final boolean _tmpAllDay;
            final int _tmp;
            _tmp = _cursor.getInt(_cursorIndexOfAllDay);
            _tmpAllDay = _tmp != 0;
            final String _tmpRecurrence;
            _tmpRecurrence = _cursor.getString(_cursorIndexOfRecurrence);
            final String _tmpSource;
            _tmpSource = _cursor.getString(_cursorIndexOfSource);
            final String _tmpRemoteId;
            if (_cursor.isNull(_cursorIndexOfRemoteId)) {
              _tmpRemoteId = null;
            } else {
              _tmpRemoteId = _cursor.getString(_cursorIndexOfRemoteId);
            }
            final Integer _tmpColorArgb;
            if (_cursor.isNull(_cursorIndexOfColorArgb)) {
              _tmpColorArgb = null;
            } else {
              _tmpColorArgb = _cursor.getInt(_cursorIndexOfColorArgb);
            }
            final Long _tmpMemberId;
            if (_cursor.isNull(_cursorIndexOfMemberId)) {
              _tmpMemberId = null;
            } else {
              _tmpMemberId = _cursor.getLong(_cursorIndexOfMemberId);
            }
            final String _tmpExcludedDates;
            _tmpExcludedDates = _cursor.getString(_cursorIndexOfExcludedDates);
            _item = new CalendarEventEntity(_tmpId,_tmpTitle,_tmpNotes,_tmpType,_tmpStartEpochMillis,_tmpEndEpochMillis,_tmpAllDay,_tmpRecurrence,_tmpSource,_tmpRemoteId,_tmpColorArgb,_tmpMemberId,_tmpExcludedDates);
            _result.add(_item);
          }
          return _result;
        } finally {
          _cursor.close();
        }
      }

      @Override
      protected void finalize() {
        _statement.release();
      }
    });
  }

  @Override
  public Object getById(final long id,
      final Continuation<? super CalendarEventEntity> $completion) {
    final String _sql = "SELECT * FROM calendar_events WHERE id = ?";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 1);
    int _argIndex = 1;
    _statement.bindLong(_argIndex, id);
    final CancellationSignal _cancellationSignal = DBUtil.createCancellationSignal();
    return CoroutinesRoom.execute(__db, false, _cancellationSignal, new Callable<CalendarEventEntity>() {
      @Override
      @Nullable
      public CalendarEventEntity call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfId = CursorUtil.getColumnIndexOrThrow(_cursor, "id");
          final int _cursorIndexOfTitle = CursorUtil.getColumnIndexOrThrow(_cursor, "title");
          final int _cursorIndexOfNotes = CursorUtil.getColumnIndexOrThrow(_cursor, "notes");
          final int _cursorIndexOfType = CursorUtil.getColumnIndexOrThrow(_cursor, "type");
          final int _cursorIndexOfStartEpochMillis = CursorUtil.getColumnIndexOrThrow(_cursor, "startEpochMillis");
          final int _cursorIndexOfEndEpochMillis = CursorUtil.getColumnIndexOrThrow(_cursor, "endEpochMillis");
          final int _cursorIndexOfAllDay = CursorUtil.getColumnIndexOrThrow(_cursor, "allDay");
          final int _cursorIndexOfRecurrence = CursorUtil.getColumnIndexOrThrow(_cursor, "recurrence");
          final int _cursorIndexOfSource = CursorUtil.getColumnIndexOrThrow(_cursor, "source");
          final int _cursorIndexOfRemoteId = CursorUtil.getColumnIndexOrThrow(_cursor, "remoteId");
          final int _cursorIndexOfColorArgb = CursorUtil.getColumnIndexOrThrow(_cursor, "colorArgb");
          final int _cursorIndexOfMemberId = CursorUtil.getColumnIndexOrThrow(_cursor, "memberId");
          final int _cursorIndexOfExcludedDates = CursorUtil.getColumnIndexOrThrow(_cursor, "excludedDates");
          final CalendarEventEntity _result;
          if (_cursor.moveToFirst()) {
            final long _tmpId;
            _tmpId = _cursor.getLong(_cursorIndexOfId);
            final String _tmpTitle;
            _tmpTitle = _cursor.getString(_cursorIndexOfTitle);
            final String _tmpNotes;
            _tmpNotes = _cursor.getString(_cursorIndexOfNotes);
            final String _tmpType;
            _tmpType = _cursor.getString(_cursorIndexOfType);
            final long _tmpStartEpochMillis;
            _tmpStartEpochMillis = _cursor.getLong(_cursorIndexOfStartEpochMillis);
            final Long _tmpEndEpochMillis;
            if (_cursor.isNull(_cursorIndexOfEndEpochMillis)) {
              _tmpEndEpochMillis = null;
            } else {
              _tmpEndEpochMillis = _cursor.getLong(_cursorIndexOfEndEpochMillis);
            }
            final boolean _tmpAllDay;
            final int _tmp;
            _tmp = _cursor.getInt(_cursorIndexOfAllDay);
            _tmpAllDay = _tmp != 0;
            final String _tmpRecurrence;
            _tmpRecurrence = _cursor.getString(_cursorIndexOfRecurrence);
            final String _tmpSource;
            _tmpSource = _cursor.getString(_cursorIndexOfSource);
            final String _tmpRemoteId;
            if (_cursor.isNull(_cursorIndexOfRemoteId)) {
              _tmpRemoteId = null;
            } else {
              _tmpRemoteId = _cursor.getString(_cursorIndexOfRemoteId);
            }
            final Integer _tmpColorArgb;
            if (_cursor.isNull(_cursorIndexOfColorArgb)) {
              _tmpColorArgb = null;
            } else {
              _tmpColorArgb = _cursor.getInt(_cursorIndexOfColorArgb);
            }
            final Long _tmpMemberId;
            if (_cursor.isNull(_cursorIndexOfMemberId)) {
              _tmpMemberId = null;
            } else {
              _tmpMemberId = _cursor.getLong(_cursorIndexOfMemberId);
            }
            final String _tmpExcludedDates;
            _tmpExcludedDates = _cursor.getString(_cursorIndexOfExcludedDates);
            _result = new CalendarEventEntity(_tmpId,_tmpTitle,_tmpNotes,_tmpType,_tmpStartEpochMillis,_tmpEndEpochMillis,_tmpAllDay,_tmpRecurrence,_tmpSource,_tmpRemoteId,_tmpColorArgb,_tmpMemberId,_tmpExcludedDates);
          } else {
            _result = null;
          }
          return _result;
        } finally {
          _cursor.close();
          _statement.release();
        }
      }
    }, $completion);
  }

  @Override
  public Flow<List<CalendarEventEntity>> observeInRange(final long rangeStart,
      final long rangeEnd) {
    final String _sql = "\n"
            + "        SELECT * FROM calendar_events\n"
            + "        WHERE startEpochMillis >= ? AND startEpochMillis < ?\n"
            + "        ORDER BY startEpochMillis ASC\n"
            + "        ";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 2);
    int _argIndex = 1;
    _statement.bindLong(_argIndex, rangeStart);
    _argIndex = 2;
    _statement.bindLong(_argIndex, rangeEnd);
    return CoroutinesRoom.createFlow(__db, false, new String[] {"calendar_events"}, new Callable<List<CalendarEventEntity>>() {
      @Override
      @NonNull
      public List<CalendarEventEntity> call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfId = CursorUtil.getColumnIndexOrThrow(_cursor, "id");
          final int _cursorIndexOfTitle = CursorUtil.getColumnIndexOrThrow(_cursor, "title");
          final int _cursorIndexOfNotes = CursorUtil.getColumnIndexOrThrow(_cursor, "notes");
          final int _cursorIndexOfType = CursorUtil.getColumnIndexOrThrow(_cursor, "type");
          final int _cursorIndexOfStartEpochMillis = CursorUtil.getColumnIndexOrThrow(_cursor, "startEpochMillis");
          final int _cursorIndexOfEndEpochMillis = CursorUtil.getColumnIndexOrThrow(_cursor, "endEpochMillis");
          final int _cursorIndexOfAllDay = CursorUtil.getColumnIndexOrThrow(_cursor, "allDay");
          final int _cursorIndexOfRecurrence = CursorUtil.getColumnIndexOrThrow(_cursor, "recurrence");
          final int _cursorIndexOfSource = CursorUtil.getColumnIndexOrThrow(_cursor, "source");
          final int _cursorIndexOfRemoteId = CursorUtil.getColumnIndexOrThrow(_cursor, "remoteId");
          final int _cursorIndexOfColorArgb = CursorUtil.getColumnIndexOrThrow(_cursor, "colorArgb");
          final int _cursorIndexOfMemberId = CursorUtil.getColumnIndexOrThrow(_cursor, "memberId");
          final int _cursorIndexOfExcludedDates = CursorUtil.getColumnIndexOrThrow(_cursor, "excludedDates");
          final List<CalendarEventEntity> _result = new ArrayList<CalendarEventEntity>(_cursor.getCount());
          while (_cursor.moveToNext()) {
            final CalendarEventEntity _item;
            final long _tmpId;
            _tmpId = _cursor.getLong(_cursorIndexOfId);
            final String _tmpTitle;
            _tmpTitle = _cursor.getString(_cursorIndexOfTitle);
            final String _tmpNotes;
            _tmpNotes = _cursor.getString(_cursorIndexOfNotes);
            final String _tmpType;
            _tmpType = _cursor.getString(_cursorIndexOfType);
            final long _tmpStartEpochMillis;
            _tmpStartEpochMillis = _cursor.getLong(_cursorIndexOfStartEpochMillis);
            final Long _tmpEndEpochMillis;
            if (_cursor.isNull(_cursorIndexOfEndEpochMillis)) {
              _tmpEndEpochMillis = null;
            } else {
              _tmpEndEpochMillis = _cursor.getLong(_cursorIndexOfEndEpochMillis);
            }
            final boolean _tmpAllDay;
            final int _tmp;
            _tmp = _cursor.getInt(_cursorIndexOfAllDay);
            _tmpAllDay = _tmp != 0;
            final String _tmpRecurrence;
            _tmpRecurrence = _cursor.getString(_cursorIndexOfRecurrence);
            final String _tmpSource;
            _tmpSource = _cursor.getString(_cursorIndexOfSource);
            final String _tmpRemoteId;
            if (_cursor.isNull(_cursorIndexOfRemoteId)) {
              _tmpRemoteId = null;
            } else {
              _tmpRemoteId = _cursor.getString(_cursorIndexOfRemoteId);
            }
            final Integer _tmpColorArgb;
            if (_cursor.isNull(_cursorIndexOfColorArgb)) {
              _tmpColorArgb = null;
            } else {
              _tmpColorArgb = _cursor.getInt(_cursorIndexOfColorArgb);
            }
            final Long _tmpMemberId;
            if (_cursor.isNull(_cursorIndexOfMemberId)) {
              _tmpMemberId = null;
            } else {
              _tmpMemberId = _cursor.getLong(_cursorIndexOfMemberId);
            }
            final String _tmpExcludedDates;
            _tmpExcludedDates = _cursor.getString(_cursorIndexOfExcludedDates);
            _item = new CalendarEventEntity(_tmpId,_tmpTitle,_tmpNotes,_tmpType,_tmpStartEpochMillis,_tmpEndEpochMillis,_tmpAllDay,_tmpRecurrence,_tmpSource,_tmpRemoteId,_tmpColorArgb,_tmpMemberId,_tmpExcludedDates);
            _result.add(_item);
          }
          return _result;
        } finally {
          _cursor.close();
        }
      }

      @Override
      protected void finalize() {
        _statement.release();
      }
    });
  }

  @NonNull
  public static List<Class<?>> getRequiredConverters() {
    return Collections.emptyList();
  }
}
