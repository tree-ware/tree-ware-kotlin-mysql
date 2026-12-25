package org.treeWare.mySql.operator.delegate

import org.lighthousegames.logging.logging
import org.treeWare.metaModel.*
import org.treeWare.model.core.*
import org.treeWare.model.operator.ElementModelError
import org.treeWare.model.operator.EntityDelegateRegistry
import org.treeWare.model.operator.ErrorCode
import org.treeWare.model.operator.SetEntityDelegate
import org.treeWare.model.operator.set.SetDelegate
import org.treeWare.model.operator.Response
import org.treeWare.model.operator.set.aux.SetAux
import org.treeWare.model.operator.set.aux.getSetAux
import org.treeWare.mySql.operator.*
import org.treeWare.mySql.util.getEntityMetaTableFullName
import org.treeWare.mySql.util.getEntityMetaTableName
import org.treeWare.mySql.util.getFlattenedKeyColumnNames
import org.treeWare.mySql.util.getTrueOwnerEntity
import org.treeWare.mySql.util.getEntityTableFullName
import org.treeWare.mySql.util.getEntityTableName
import java.sql.Connection
import java.sql.PreparedStatement
import java.sql.SQLException
import java.time.Clock
import java.time.Instant

internal data class EntitySqlCommand(
    val action: String,
    val entityPath: String,
    val statement: PreparedStatement,
    val rowCount: Int? = 1 // not checked if null
)

/**
 * Creates and issues set-commands for MySQL.
 * The commands are issued only if a connection is specified.
 */
internal class MySqlSetDelegate(
    resolvedRootMeta: EntityModel,
    private val entityDelegates: EntityDelegateRegistry<SetEntityDelegate>?,
    private val connection: Connection?,
    private val logCommands: Boolean = false,
    private val databasePrefix: String? = null,
    private val clock: Clock = Clock.systemUTC(),
    private val issueCommands: Boolean = true
) : SetDelegate {
    // NOTE: the order of commands is important since MySQL does not support deferring constraint checks
    // to the end of the transaction.
    // 1) Recursive associations need to be cleared before entities can be deleted
    // 2) Entities should be deleted before entities are created or updated to ensure associations to them are not made.
    // 3) Entities should be created before old entities are updated in case the latter creates associations to the new
    //    entities.
    // 4) Associations in the new entities need to be created after entities are created else forward-associations will
    //    fail.
    // 5) Existing entities must be updated last so that association updates will succeed (or fail if they point to
    //    deleted entities).
    val commands: List<EntitySqlCommand>
        get() = deleteAssociationCommands +
                // Dropped-set members and empty-root-wipe cascades run before
                // row deletes so members are gone before any row delete that
                // foreign keys could block.
                deleteNestedCommands +
                deleteCompositionCommands +
                createCompositionCommands +
                createAssociationCommands +
                updateCompositionCommands

    private val rootTableName: String

    init {
        if (connection != null && connection.autoCommit) {
            throw IllegalStateException("SQL connection should not be in auto-commit mode")
        }
        rootTableName = getEntityMetaTableName(resolvedRootMeta)
    }

    override fun begin(): Response {
        // Use the same value of now for all entities in the model.
        now = nowAsIso8601(clock)
        return Response.Success
    }

    override fun setEntity(
        setAux: SetAux,
        entity: EntityModel,
        fieldPath: String,
        entityPath: String,
        ancestorKeys: List<Keys>,
        keys: List<SingleFieldModel>,
        associations: List<FieldModel>,
        other: List<FieldModel>
    ): Response {
        val tableName = getEntityTableFullName(entity, databasePrefix)
        // Keys are match identity for set elements, but an entity that is the
        // value of a single field is matched by field name, so its keys are
        // ordinary values: they are updated in place and never used to locate
        // the row (mirroring `InMemorySetDelegate`).
        val parentIsSingle = entity.parent?.elementType == ModelElementType.SINGLE_FIELD
        when (setAux) {
            SetAux.CREATE -> addCreateCommands(
                tableName,
                fieldPath,
                entityPath,
                ancestorKeys,
                keys,
                associations,
                // Keys of single-field children also arrive in `other`; they
                // are already inserted from `keys`, so they must not be
                // inserted twice.
                other.filterNot { isKeyField(it) }
            )

            SetAux.UPDATE -> {
                val (updateFields, droppedSets) = partitionDroppedSets(associations + other)
                addDroppedSetCommands(droppedSets, entityPath)
                addUpdateCommands(
                    tableName,
                    fieldPath,
                    entityPath,
                    keys,
                    updateFields,
                    includeKeysInWhere = !parentIsSingle
                )
            }
            // A row DELETE removes the entity's row whole, so a subtree is only
            // deleted when the request explicitly empties it: every
            // composition descendant must be listed for deletion (or the
            // stored entity must already be empty of composition content).
            // Any stored child row the request leaves behind makes the
            // database itself reject the parent-row delete with a foreign-key
            // error (mirrored by `InMemorySetDelegate`, which fails the
            // delete instead). A keys-only DELETE names the entity itself;
            // any other DELETE with DELETE-marked composition children names
            // the whole subtree, provided every other non-key single in the
            // meta-model is nulled in the request (unmentioned singles are
            // retained, so such a request is only a partial field-level
            // delete). A DELETE without DELETE-marked composition children
            // is a partial field-level delete handled with an UPDATE that
            // retains the shell.
            SetAux.DELETE -> {
                val (updateFields, droppedSets) = partitionDroppedSets(associations + other)
                // Dropped compositions have no member identity, so their rows
                // are removed by field-path prefix. The set field itself is
                // explicitly emptied by the null marker.
                addDroppedSetCommands(droppedSets, entityPath)
                if (isRootEntity(entity)) {
                    if (entity.fields.isEmpty()) {
                        // An empty root DELETE wipes the whole tree: nested
                        // rows have no identity in this request, so they are
                        // removed by field-path prefix.
                        addDeleteCommands(tableName, fieldPath, entityPath, keys, entity)
                        addNestedDropCommands(
                            requireNotNull(entity.meta) { "Entity at $entityPath does not have meta" },
                            entityPath
                        )
                    } else addFieldDeleteCommands(
                        tableName,
                        fieldPath,
                        entityPath,
                        keys,
                        updateFields,
                        parentIsSingle
                    )
                } else if (isKeysOnly(entity) || (hasDeleteChildren(entity) && isFullyNulled(entity))) {
                    addDeleteCommands(tableName, fieldPath, entityPath, keys, entity)
                } else addFieldDeleteCommands(
                    tableName,
                    fieldPath,
                    entityPath,
                    keys,
                    updateFields,
                    parentIsSingle
                )
            }
        }
        return Response.Success
    }

    override fun end(): Response = issueCommands()

    private fun addCreateCommands(
        tableName: String,
        fieldPath: String,
        entityPath: String,
        ancestorKeys: List<Keys>,
        keys: List<SingleFieldModel>,
        associations: List<FieldModel>,
        other: List<FieldModel>
    ) {
        if (connection == null) return
        val insertBuilder = InsertCommandBuilder(tableName)
        val updateBuilder = UpdateCommandBuilder(tableName)
        insertBuilder.addColumn(
            SingleValuedSqlColumn(
                null,
                CREATED_ON_COLUMN_NAME,
                TypedValue(CREATED_ON_COLUMN_SQL_TYPE, now)
            )
        )
        insertBuilder.addColumn(
            SingleValuedSqlColumn(
                null,
                UPDATED_ON_COLUMN_NAME,
                TypedValue(UPDATED_ON_COLUMN_SQL_TYPE, now)
            )
        )
        insertBuilder.addColumn(
            SingleValuedSqlColumn(
                null,
                FIELD_PATH_COLUMN_NAME,
                TypedValue(FIELD_PATH_COLUMN_SQL_TYPE, fieldPath)
            )
        )
        val ancestorKeyCount = addAncestorKeys(ancestorKeys, insertBuilder)
        if (ancestorKeyCount == 0) {
            val isRoot = ancestorKeys.size == 1
            val namePrefix = if (isRoot) null else rootTableName
            insertBuilder.addColumn(
                SingleValuedSqlColumn(
                    namePrefix,
                    SINGLETON_KEY_COLUMN_NAME,
                    TypedValue(SINGLETON_KEY_COLUMN_SQL_TYPE, SINGLETON_KEY_COLUMN_VALUE)
                )
            )
        }
        keys.forEach { insertBuilder.addColumns(getSqlColumns(null, it, entityDelegates)) }
        other.forEach { insertBuilder.addColumns(getSqlColumns(null, it, entityDelegates)) }
        createCompositionCommands.add(
            EntitySqlCommand(
                "create",
                entityPath,
                insertBuilder.prepareStatement(connection)
            )
        )
        if (associations.isNotEmpty()) {
            // TODO(performance): set updated-on & keys in updateBuilder at the same time as insertBuilder.
            updateBuilder.addUpdateColumn(
                SingleValuedSqlColumn(
                    null,
                    UPDATED_ON_COLUMN_NAME,
                    TypedValue(UPDATED_ON_COLUMN_SQL_TYPE, now)
                )
            )
            keys.forEach { updateBuilder.addWhereColumns(getSqlColumns(null, it, entityDelegates)) }
            updateBuilder.addWhereColumn(
                SingleValuedSqlColumn(
                    null,
                    FIELD_PATH_COLUMN_NAME,
                    TypedValue(FIELD_PATH_COLUMN_SQL_TYPE, fieldPath)
                )
            )
            associations.forEach { updateBuilder.addUpdateColumns(getSqlColumns(null, it, entityDelegates)) }
            createAssociationCommands.add(
                EntitySqlCommand("create association in entity", entityPath, updateBuilder.prepareStatement(connection))
            )
        }
    }

    private fun addUpdateCommands(
        tableName: String,
        fieldPath: String,
        entityPath: String,
        keys: List<SingleFieldModel>,
        updateFields: List<FieldModel>,
        includeKeysInWhere: Boolean
    ) {
        if (connection == null) return
        val updateBuilder = UpdateCommandBuilder(tableName)
        updateBuilder.addUpdateColumn(
            SingleValuedSqlColumn(
                null,
                UPDATED_ON_COLUMN_NAME,
                TypedValue(UPDATED_ON_COLUMN_SQL_TYPE, now)
            )
        )
        if (includeKeysInWhere) keys.forEach { updateBuilder.addWhereColumns(getSqlColumns(null, it, entityDelegates)) }
        updateBuilder.addWhereColumn(
            SingleValuedSqlColumn(

                null,
                FIELD_PATH_COLUMN_NAME,
                TypedValue(FIELD_PATH_COLUMN_SQL_TYPE, fieldPath)
            )
        )
        updateFields.forEach { updateBuilder.addUpdateColumns(getSqlColumns(null, it, entityDelegates)) }
        updateCompositionCommands.add(
            EntitySqlCommand(
                "update",
                entityPath,
                updateBuilder.prepareStatement(connection)
            )
        )
    }

    /**
     * Issues an UPDATE clearing the null-marked fields of a partial
     * field-level DELETE request (present-with-null singles and null-marked
     * association sets). Dropped composition sets are deleted by the caller
     * via [addDroppedSetCommands]. Valued fields cannot appear here (rejected
     * by `validateSet`) and keys are identity, so both are skipped.
     *
     * `rowCount` is `null`: deleting a missing entity is a no-op success
     * (mirroring `InMemorySetDelegate`), so a field-level DELETE that matches
     * no rows must also succeed.
     */
    private fun addFieldDeleteCommands(
        tableName: String,
        fieldPath: String,
        entityPath: String,
        keys: List<SingleFieldModel>,
        updateFields: List<FieldModel>,
        parentIsSingle: Boolean
    ) {
        if (connection == null) return
        val nullMarkers = updateFields.filter { isNullMarker(it) && !isKeyField(it) }
        val clearedDelegatedSingles = updateFields.filter { isWholeDeletedDelegatedSingle(it) && !isKeyField(it) }
        if (nullMarkers.isEmpty() && clearedDelegatedSingles.isEmpty()) return
        val updateBuilder = UpdateCommandBuilder(tableName)
        updateBuilder.addUpdateColumn(
            SingleValuedSqlColumn(
                null,
                UPDATED_ON_COLUMN_NAME,
                TypedValue(UPDATED_ON_COLUMN_SQL_TYPE, now)
            )
        )
        if (!parentIsSingle) keys.forEach { updateBuilder.addWhereColumns(getSqlColumns(null, it, entityDelegates)) }
        updateBuilder.addWhereColumn(
            SingleValuedSqlColumn(
                null,
                FIELD_PATH_COLUMN_NAME,
                TypedValue(FIELD_PATH_COLUMN_SQL_TYPE, fieldPath)
            )
        )
        nullMarkers.forEach { updateBuilder.addUpdateColumns(getSqlColumns(null, it, entityDelegates)) }
        // A keys-only DELETE of an inline (delegated) single composition
        // specifies the value itself (mirroring `InMemorySetDelegate`, which
        // detaches it): clear its column. (A null marker for the same field
        // is handled above; anything else is contract-invalid input.)
        clearedDelegatedSingles.forEach {
            val fieldMeta = requireNotNull(it.meta) { "Field meta is missing" }
            updateBuilder.addUpdateColumn(SingleValuedSqlColumn(null, getMetaName(fieldMeta), null))
        }
        // `rowCount` is `null` to allow delete-related commands to pass even if they don't match any rows.
        updateCompositionCommands.add(
            EntitySqlCommand(
                "delete fields in",
                entityPath,
                updateBuilder.prepareStatement(connection),
                null
            )
        )
    }

    /**
     * Returns true if [entity] has no non-key fields (it is empty or carries
     * only keys). Such a DELETE request specifies the entity itself and
     * removes it whole (mirroring `InMemorySetDelegate`).
     */
    private fun isKeysOnly(entity: EntityModel): Boolean =
        entity.fields.values.all { isKeyField(it) }

    private fun isNullMarker(field: FieldModel): Boolean = when (field) {
        is SingleFieldModel -> field.value == null
        is SetFieldModel -> field.isNull
        else -> false
    }

    /**
     * Returns true if [entity] explicitly lists composition children for
     * deletion (a DELETE aux on a composition field or on a composition
     * value or set member). Together with [isFullyNulled], such a request
     * names the whole subtree: its row is deleted whole, and any stored
     * child row it leaves behind makes the database reject the delete with
     * a foreign-key error.
     */
    private fun hasDeleteChildren(entity: EntityModel): Boolean =
        entity.fields.values.any { field ->
            if (isKeyField(field)) return@any false
            if (getSetAux(field) == SetAux.DELETE) return@any true
            when (field) {
                is SingleFieldModel -> {
                    val value = field.value
                    value is EntityModel && getSetAux(value) == SetAux.DELETE
                }
                is SetFieldModel -> !field.isNull &&
                    field.values.any {
                        (it as? EntityModel)?.let { member -> getSetAux(member) == SetAux.DELETE } ?: false
                    }
                else -> false
            }
        }

    /**
     * Returns true if every non-key, non-composition, non-association single
     * in the meta-model is nulled in [entity] (keys need no marker,
     * composition children are listed for deletion instead, and associations
     * die with the row). Together with [hasDeleteChildren], this distinguishes
     * an explicit whole-subtree delete (row deleted whole) from a partial
     * field-level delete whose unmentioned singles must be retained.
     */
    private fun isFullyNulled(entity: EntityModel): Boolean {
        val meta = entity.meta ?: return false
        return getFieldsMeta(meta).values.all { fieldMetaElement ->
            val fieldMeta = fieldMetaElement as? EntityModel ?: return@all true
            if (isKeyFieldMeta(fieldMeta)) return@all true
            val fieldType = getFieldTypeMeta(fieldMeta)
            if (fieldType == FieldType.COMPOSITION || fieldType == FieldType.ASSOCIATION) return@all true
            if (getMultiplicityMeta(fieldMeta) == Multiplicity.SET) {
                // Dropped sets are explicitly emptied by their null marker.
                val requestField = entity.getField(getMetaName(fieldMeta)) as? SetFieldModel ?: return@all false
                return@all requestField.isNull
            }
            val requestField = entity.getField(getMetaName(fieldMeta)) as? SingleFieldModel ?: return@all false
            requestField.value == null
        }
    }

    /**
     * Returns true if [field] is an inline (delegated) single composition
     * whose whole value is marked DELETE and carries no non-key fields. Such
     * a request specifies the inline value itself (mirroring
     * `InMemorySetDelegate`, which detaches it), so the column is cleared
     * rather than written.
     */
    private fun isWholeDeletedDelegatedSingle(field: FieldModel): Boolean {
        if (field !is SingleFieldModel) return false
        val value = field.value as? EntityModel ?: return false
        if (getSetAux(value) != SetAux.DELETE) return false
        if (!isKeysOnly(value)) return false
        return isSingleValueDelegated(field.meta)
    }

    /**
     * Splits [fields] into ordinary update fields and dropped compositions
     * (null-marked composition sets and null-marked non-delegated single
     * compositions). Dropped compositions have no member identity, so their
     * rows are removed by [addDroppedSetCommands] instead of the UPDATE.
     * Everything else — including null-marked association sets and null-marked
     * delegated (inline) single compositions — stays with the update fields:
     * they clear their columns like any other null marker.
     */
    private fun partitionDroppedSets(fields: List<FieldModel>): Pair<List<FieldModel>, List<FieldModel>> {
        val updateFields = mutableListOf<FieldModel>()
        val dropped = mutableListOf<FieldModel>()
        fields.forEach { field ->
            val fieldMeta = requireNotNull(field.meta) { "Field meta is missing" }
            val isNullComposition = when (field) {
                is SetFieldModel -> field.isNull && getFieldTypeMeta(fieldMeta) == FieldType.COMPOSITION
                is SingleFieldModel -> field.value == null && getFieldTypeMeta(fieldMeta) == FieldType.COMPOSITION &&
                        !isSingleValueDelegated(fieldMeta)
                else -> false
            }
            if (isNullComposition) dropped.add(field)
            else updateFields.add(field)
        }
        return updateFields to dropped
    }

    private fun isSingleValueDelegated(fieldMeta: EntityModel?): Boolean {
        val compositionMeta = getMetaModelResolved(fieldMeta)?.compositionMeta
        val entityFullName = getMetaModelResolved(compositionMeta)?.fullName
        return entityFullName != null && entityDelegates?.get(entityFullName)?.isSingleValue() == true
    }

    /**
     * Deletes rows nested under an empty-root whole-tree wipe, cascading into
     * nested composition tables. Rows are addressed by the stored `field_path`
     * prefix. Non-root subtree deletes must list every descendant instead:
     * any stored child row left behind makes the database reject the
     * parent-row delete with a foreign-key error.
     *
     * `rowCount` is `null` to allow delete-related commands to pass even if
     * they don't match any rows.
     */
    private fun addNestedDropCommands(entityMeta: EntityModel, entityPath: String) {
        if (connection == null) return
        val prefix = if (entityPath == "/") "/" else "$entityPath/"
        // Tables are collected nested-first (post-order), so members are
        // deleted before the rows that foreign keys require to exist.
        collectNestedDropTables(entityMeta).forEach { tableName ->
            val sql = "DELETE FROM $tableName WHERE $FIELD_PATH_COLUMN_NAME LIKE ? ESCAPE '\\\\';"
            val statement = connection.prepareStatement(sql)
            statement.setString(1, escapeLikePattern(prefix) + "%")
            deleteNestedCommands.add(
                EntitySqlCommand("delete", prefix, statement, null)
            )
        }
    }

    /**
     * Deletes the rows of dropped compositions, cascading into nested
     * composition tables. Rows are addressed by the stored `field_path`: the
     * composition's own path for direct rows and the path prefix for rows
     * nested in deeper tables.
     *
     * `rowCount` is `null` to allow delete-related commands to pass even if
     * they don't match any rows.
     */
    private fun addDroppedSetCommands(dropped: List<FieldModel>, parentEntityPath: String) {
        if (connection == null) return
        dropped.forEach { field ->
            val fieldName = getFieldName(field)
            val fieldPath =
                if (parentEntityPath == "/") "/$fieldName" else "$parentEntityPath/$fieldName"
            collectDropTables(field).forEach { tableName ->
                val sql = "DELETE FROM $tableName WHERE $FIELD_PATH_COLUMN_NAME = ? " +
                        "OR $FIELD_PATH_COLUMN_NAME LIKE ? ESCAPE '\\\\';"
                val statement = connection.prepareStatement(sql)
                statement.setString(1, fieldPath)
                statement.setString(2, escapeLikePattern(fieldPath) + "/%")
                deleteNestedCommands.add(
                    EntitySqlCommand("delete", fieldPath, statement, null)
                )
            }
        }
    }

    /**
     * Collects the tables holding the rows of the dropped composition [field]
     * (nested tables before the dropped table itself), skipping entity types
     * stored inline by single-value delegates.
     */
    private fun collectDropTables(field: FieldModel): List<String> {
        if (isSingleValueDelegated(field.meta)) return emptyList()
        val targetMeta = getMetaModelResolved(field.meta)?.compositionMeta
            ?: throw IllegalStateException("Composition meta-model is not resolved")
        val targetTable = getEntityMetaTableFullName(targetMeta, databasePrefix)
        val tables = mutableListOf<String>()
        // Seed with the target table so recursive entities do not add it
        // twice; deeper same-table rows share the delete prefix.
        collectNestedDropTablesInto(targetMeta, tables, mutableSetOf(targetTable))
        tables.add(targetTable)
        return tables
    }

    /**
     * Collects the tables holding rows nested under [entityMeta] (nested
     * tables before the tables that own them), skipping entity types stored
     * inline by single-value delegates.
     */
    private fun collectNestedDropTables(entityMeta: EntityModel): List<String> {
        val tables = mutableListOf<String>()
        collectNestedDropTablesInto(entityMeta, tables, mutableSetOf())
        return tables
    }

    /**
     * Depth-first post-order collection: each table is emitted after the
     * tables nested under it, so cascade deletes remove member rows before
     * the rows foreign keys require to exist. Tables are marked on entry to
     * break recursive-entity cycles; same-table descendants are removed by
     * the same field-path-prefix statement.
     */
    private fun collectNestedDropTablesInto(
        entityMeta: EntityModel,
        tables: MutableList<String>,
        visited: MutableSet<String>
    ) {
        getFieldsMeta(entityMeta).values
            .filter { isCompositionFieldMeta(it as EntityModel) && !isKeyFieldMeta(it as EntityModel) }
            .forEach { fieldMeta ->
                if (isSingleValueDelegated(fieldMeta as EntityModel)) return@forEach
                val targetMeta = getMetaModelResolved(fieldMeta)?.compositionMeta
                    ?: throw IllegalStateException("Composition meta-model is not resolved")
                val tableName = getEntityMetaTableFullName(targetMeta, databasePrefix)
                if (!visited.add(tableName)) return@forEach
                collectNestedDropTablesInto(targetMeta, tables, visited)
                tables.add(tableName)
            }
    }

    private fun addDeleteCommands(
        tableName: String,
        fieldPath: String,
        entityPath: String,
        keys: List<SingleFieldModel>,
        entity: EntityModel
    ) {
        if (connection == null) return
        // Associations can prevent deletion, so they need to be cleared first.
        val entityMeta = entity.meta ?: throw IllegalStateException("Meta is missing for entity $fieldPath")
        val associationFieldsMeta =
            getFieldsMeta(entityMeta).values.filter { isAssociationFieldMeta(it as EntityModel) }
        if (associationFieldsMeta.isNotEmpty()) {
            val updateBuilder = UpdateCommandBuilder(tableName)
            keys.forEach { updateBuilder.addWhereColumns(getSqlColumns(null, it, entityDelegates)) }
            updateBuilder.addWhereColumn(
                SingleValuedSqlColumn(
                    null,
                    FIELD_PATH_COLUMN_NAME,
                    TypedValue(FIELD_PATH_COLUMN_SQL_TYPE, fieldPath)
                )
            )
            associationFieldsMeta.forEach { clearAssociationColumns(it as EntityModel, updateBuilder) }
            // `rowCount` is `null` to allow delete-related commands to pass even if they don't match any rows.
            deleteAssociationCommands.add(
                EntitySqlCommand("clear associations in", entityPath, updateBuilder.prepareStatement(connection), null)
            )
        }

        val deleteBuilder = DeleteCommandBuilder(tableName)
        keys.forEach { deleteBuilder.addWhereColumns(getSqlColumns(null, it, entityDelegates)) }
        deleteBuilder.addWhereColumn(
            SingleValuedSqlColumn(
                null,
                FIELD_PATH_COLUMN_NAME,
                TypedValue(FIELD_PATH_COLUMN_SQL_TYPE, fieldPath)
            )
        )
        // Issue delete commands in reverse order (by using addFirst() to add new delete commands) so that leaf entities
        // get deleted before their ancestors. i.e. bottoms-up. Top-down will not work due to foreign-key constraints.
        // `rowCount` is `null` to allow delete-related commands to pass even if they don't match any rows.
        deleteCompositionCommands.addFirst(
            EntitySqlCommand(
                "delete",
                entityPath,
                deleteBuilder.prepareStatement(connection),
                null
            )
        )
    }

    /** Adds ancestor keys and returns the number of ancestor keys added. */
    private fun addAncestorKeys(ancestorKeys: List<Keys>, builder: InsertCommandBuilder): Int {
        var ancestorKeyCount = 0
        // When there are recursive entities, record only the first and skip the remaining.
        // Recursive entities will be next to each other and have the same table name.
        // The following variable helps identify recursive entities that should be skipped.
        var previousAncestorTableName: String? = null
        ancestorKeys.forEachIndexed { index, ancestor ->
            // First Keys is current entity's keys, not an ancestor's.
            if (index == 0) return@forEachIndexed
            val ancestorFirstKey = ancestor.available.firstOrNull() ?: return@forEachIndexed
            val ancestorEntity = getTrueOwnerEntity(ancestorFirstKey)
            val ancestorTableName = getEntityTableName(ancestorEntity)
            if (ancestorTableName == previousAncestorTableName) return@forEachIndexed
            ancestor.available.forEach {
                builder.addColumns(getSqlColumns(ancestorTableName, it, entityDelegates))
                ++ancestorKeyCount
            }
            previousAncestorTableName = ancestorTableName
        }
        return ancestorKeyCount
    }

    private fun issueCommands(): Response {
        if (connection == null || !issueCommands) return Response.Success
        val errors = mutableListOf<ElementModelError>()
        commands.forEach { command ->
            if (logCommands) logger.info { command }
            try {
                val rowCount = command.statement.use { it.executeUpdate() }
                if (command.rowCount != null && rowCount != command.rowCount) {
                    errors.add(ElementModelError(command.entityPath, "unable to ${command.action}"))
                }
            } catch (e: SQLException) {
                val reason = getReadableReason(e)
                errors.add(ElementModelError(command.entityPath, "unable to ${command.action}: $reason"))
            }
        }
        return if (errors.isEmpty()) {
            if (logCommands) logger.info { "commit" }
            connection.commit()
            Response.Success
        } else {
            if (logCommands) logger.info { "rollback" }
            connection.rollback()
            Response.ErrorList(ErrorCode.CLIENT_ERROR, errors)
        }
    }

    private var now = ""
    private val deleteAssociationCommands = mutableListOf<EntitySqlCommand>()
    private val deleteNestedCommands = mutableListOf<EntitySqlCommand>()
    private val deleteCompositionCommands = ArrayDeque<EntitySqlCommand>()
    private val createCompositionCommands = mutableListOf<EntitySqlCommand>()
    private val createAssociationCommands = mutableListOf<EntitySqlCommand>()
    private val updateCompositionCommands = mutableListOf<EntitySqlCommand>()
}

private fun clearAssociationColumns(fieldMeta: EntityModel, builder: UpdateCommandBuilder) {
    val fieldName = getMetaName(fieldMeta)
    val targetEntityMeta = getMetaModelResolved(fieldMeta)?.associationMeta?.targetEntityMeta
        ?: throw IllegalStateException("Association meta-model is not resolved")
    val targetKeyFieldsMeta = getKeyFieldsMeta(targetEntityMeta)
    targetKeyFieldsMeta.flatMap { getFlattenedKeyColumnNames(it) }.forEach { targetKeyName ->
        builder.addUpdateColumn(SingleValuedSqlColumn(fieldName, targetKeyName, null))
    }
}

/** Escapes LIKE wildcards so a field path matches literally under `LIKE ... ESCAPE '\\'`. */
private fun escapeLikePattern(value: String): String =
    value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")

private fun nowAsIso8601(clock: Clock): String =
    // Convert to milliseconds first so that microseconds are not in the resulting string.
    timestampMillisecondsAsIso8601(Instant.now(clock).toEpochMilli().toULong())

private fun getReadableReason(e: SQLException): String = when (e.errorCode) {
    1062 -> "duplicate"
    1451 -> "has children or source entity"
    1452 -> "no parent or target entity"
    else -> "error code ${e.errorCode}"
}

private val logger = logging()