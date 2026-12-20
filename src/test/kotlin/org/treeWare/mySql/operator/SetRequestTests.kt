package org.treeWare.mySql.operator

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.treeWare.model.core.AssociationModel
import org.treeWare.model.core.EntityModel
import org.treeWare.model.core.MutableEntityModel
import org.treeWare.model.core.PrimitiveModel
import org.treeWare.model.core.SetFieldModel
import org.treeWare.model.core.SingleFieldModel
import org.treeWare.model.decodeJsonStringIntoEntity
import org.treeWare.model.operator.EntityDelegateRegistry
import org.treeWare.model.operator.GetEntityDelegate
import org.treeWare.model.operator.GetOperatorId
import org.treeWare.model.operator.OperatorEntityDelegateRegistry
import org.treeWare.model.operator.Response
import org.treeWare.model.operator.SetEntityDelegate
import org.treeWare.model.operator.SetOperatorId
import org.treeWare.model.operator.difference
import org.treeWare.model.operator.equals
import org.treeWare.model.operator.set.assertSetResponse
import org.treeWare.model.operator.set.aux.SetAux
import org.treeWare.model.operator.set.aux.setSetAux
import org.treeWare.mySql.operator.delegate.registerMySqlOperatorEntityDelegates
import org.treeWare.mySql.test.clearDatabase
import org.treeWare.mySql.test.metaModel.mySqlAddressBookMetaModel
import org.treeWare.mySql.test.metaModel.mySqlAddressBookRootEntityFactory
import org.treeWare.mySql.test.metaModel.mySqlAddressBookRootEntityMeta
import org.treeWare.mySql.test.testDataSource
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val TEST_DATABASE = "test__address_book"

private const val CLARK_ID = "cc477201-48ec-4367-83a4-7fdbd92f8a6f"
private const val LOIS_ID = "a8aacf55-7810-4b43-afe5-4344f25435fd"
private const val JIMMY_ID = "ec983c56-320f-4d66-9dde-f180e8ac3807"

private val clock = Clock.fixed(Instant.parse("2022-04-14T00:40:41.450Z"), ZoneOffset.UTC)

/**
 * Focused set-request tests for `Difference#toSetRequest()` output (issue #118).
 *
 * Each test seeds the database with an `old` tree (as CREATE), converts
 * `difference(old, new)` into a set-request, applies it, and reads the tree
 * back with `get`, asserting the response equals `new` plus the
 * behavior-specific expectation:
 * - null single-field values clear the field (deletion markers),
 * - association updates replace the old target completely,
 * - single-composition keys update in place.
 */
@Tag("integrationTest")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SetRequestTests {
    private val operatorEntityDelegateRegistry = OperatorEntityDelegateRegistry()
    private val setEntityDelegates: EntityDelegateRegistry<SetEntityDelegate>?
    private val getEntityDelegates: EntityDelegateRegistry<GetEntityDelegate>?

    init {
        registerMySqlOperatorEntityDelegates(operatorEntityDelegateRegistry)
        setEntityDelegates = operatorEntityDelegateRegistry.get(SetOperatorId)
        getEntityDelegates = operatorEntityDelegateRegistry.get(GetOperatorId)

        val createDbEntityDelegates = operatorEntityDelegateRegistry.get(GenerateDdlCommandsOperatorId)
        createDatabase(mySqlAddressBookMetaModel, createDbEntityDelegates, testDataSource, databasePrefix = "test")
    }

    @AfterEach
    fun afterEach() {
        clearDatabase(testDataSource, TEST_DATABASE)
    }

    @Test
    fun `nulled single field in update clears the field`() {
        val old = decodeTree(
            """
            |{
            |  "name": "Super Heroes",
            |  "person": [
            |    {
            |      "id": "$CLARK_ID",
            |      "first_name": "Clark",
            |      "last_name": "Kent",
            |      "hero_name": "Superman"
            |    }
            |  ]
            |}
            """.trimMargin()
        )
        // Only `hero_name` is cleared in `new`: `difference` turns the
        // omission into a null deletion marker in the set-request, so the
        // stored row loses the value.
        val new = decodeTree(
            """
            |{
            |  "name": "Super Heroes",
            |  "person": [
            |    {
            |      "id": "$CLARK_ID",
            |      "first_name": "Clark",
            |      "last_name": "Kent"
            |    }
            |  ]
            |}
            """.trimMargin()
        )
        // The equality get-request omits the cleared field (MySQL `get`
        // materializes cleared columns as explicit nulls, which `equals`
        // distinguishes from missing fields); a second get-request verifies
        // the clear itself.
        val getRequest = """
            |{
            |  "name": null,
            |  "person": [
            |    {
            |      "id": null,
            |      "first_name": null,
            |      "last_name": null
            |    }
            |  ]
            |}
        """.trimMargin()
        val response = setRequestRoundTrip(old, new, getRequest)
        assertTrue(equals(new, response), "Response differs from new")
        assertEquals("Kent", fieldValue(findPerson(response, CLARK_ID), "last_name"), "Unchanged field must be retained")
        val clearCheckRequest = """
            |{
            |  "person": [
            |    {
            |      "id": null,
            |      "hero_name": null
            |    }
            |  ]
            |}
        """.trimMargin()
        val clearCheck = getTree(clearCheckRequest)
        assertNull(fieldValue(findPerson(clearCheck, CLARK_ID), "hero_name"), "Cleared hero_name survived the update")
    }

    @Test
    fun `association update replaces the old target`() {
        // Lois and Jimmy carry an empty `relation` set in both trees: MySQL
        // `get` materializes empty composition sets, so the empty sets keep
        // the equality check meaningful without adding noise to the
        // set-request (an omitted set would read as a deletion).
        val old = decodeTree(
            """
            |{
            |  "name": "Super Heroes",
            |  "person": [
            |    {
            |      "id": "$CLARK_ID",
            |      "first_name": "Clark",
            |      "last_name": "Kent",
            |      "relation": [
            |        {
            |          "id": "05ade278-4b44-43da-a0cc-14463854e397",
            |          "relationship": "colleague",
            |          "person": {
            |            "person": [
            |              {
            |                "id": "$LOIS_ID"
            |              }
            |            ]
            |          }
            |        }
            |      ]
            |    },
            |    {
            |      "id": "$LOIS_ID",
            |      "first_name": "Lois",
            |      "last_name": "Lane",
            |      "relation": []
            |    },
            |    {
            |      "id": "$JIMMY_ID",
            |      "first_name": "Jimmy",
            |      "last_name": "Olsen",
            |      "relation": []
            |    }
            |  ]
            |}
            """.trimMargin()
        )
        val new = decodeTree(
            """
            |{
            |  "name": "Super Heroes",
            |  "person": [
            |    {
            |      "id": "$CLARK_ID",
            |      "first_name": "Clark",
            |      "last_name": "Kent",
            |      "relation": [
            |        {
            |          "id": "05ade278-4b44-43da-a0cc-14463854e397",
            |          "relationship": "colleague",
            |          "person": {
            |            "person": [
            |              {
            |                "id": "$JIMMY_ID"
            |              }
            |            ]
            |          }
            |        }
            |      ]
            |    },
            |    {
            |      "id": "$LOIS_ID",
            |      "first_name": "Lois",
            |      "last_name": "Lane",
            |      "relation": []
            |    },
            |    {
            |      "id": "$JIMMY_ID",
            |      "first_name": "Jimmy",
            |      "last_name": "Olsen",
            |      "relation": []
            |    }
            |  ]
            |}
            """.trimMargin()
        )
        val getRequest = """
            |{
            |  "name": null,
            |  "person": [
            |    {
            |      "id": null,
            |      "first_name": null,
            |      "last_name": null,
            |      "relation": [
            |        {
            |          "id": null,
            |          "relationship": null,
            |          "person": {
            |            "person": [
            |              {
            |                "id": null
            |              }
            |            ]
            |          }
            |        }
            |      ]
            |    }
            |  ]
            |}
        """.trimMargin()
        val response = setRequestRoundTrip(old, new, getRequest)
        assertTrue(equals(new, response), "Response differs from new")
        val clarkRelations = (findPerson(response, CLARK_ID).getField("relation") as? SetFieldModel)
            ?: throw AssertionError("Response Clark has no relation field")
        assertEquals(1, clarkRelations.values.size, "Stale association path survived the update")
        val targets = associationTargets(clarkRelations.values.single() as EntityModel, "person", "person")
        assertEquals(1, targets.size, "Stale association target survived the update")
        assertEquals(JIMMY_ID, fieldValue(targets.single(), "id"))
    }

    @Test
    fun `update overwrites keys of single composition entities`() {
        val old = decodeTree(
            """
            |{
            |  "name": "Super Heroes",
            |  "person": [
            |    {
            |      "id": "$CLARK_ID",
            |      "first_name": "Clark",
            |      "last_name": "Kent",
            |      "keyless": {
            |        "name": "k",
            |        "keyed_child": {
            |          "name": "old",
            |          "other": 1
            |        },
            |        "keyless_child": {
            |          "name": "c"
            |        }
            |      }
            |    }
            |  ]
            |}
            """.trimMargin()
        )
        // Only the key changes; nothing else in the request is updated.
        val new = decodeTree(
            """
            |{
            |  "name": "Super Heroes",
            |  "person": [
            |    {
            |      "id": "$CLARK_ID",
            |      "first_name": "Clark",
            |      "last_name": "Kent",
            |      "keyless": {
            |        "name": "k",
            |        "keyed_child": {
            |          "name": "new",
            |          "other": 1
            |        },
            |        "keyless_child": {
            |          "name": "c"
            |        }
            |      }
            |    }
            |  ]
            |}
            """.trimMargin()
        )
        val getRequest = """
            |{
            |  "name": null,
            |  "person": [
            |    {
            |      "id": null,
            |      "first_name": null,
            |      "last_name": null,
            |      "keyless": {
            |        "name": null,
            |        "keyed_child": {
            |          "name": null,
            |          "other": null
            |        },
            |        "keyless_child": {
            |          "name": null
            |        }
            |      }
            |    }
            |  ]
            |}
        """.trimMargin()
        val response = setRequestRoundTrip(old, new, getRequest)
        assertTrue(equals(new, response), "Response differs from new")
        // The keyed child is matched by field name (its parent is a single
        // field), so its key is an ordinary value and is overwritten.
        val keyless = (findPerson(response, CLARK_ID).getField("keyless") as SingleFieldModel).value as EntityModel
        val keyedChild = (keyless.getField("keyed_child") as SingleFieldModel).value as EntityModel
        assertEquals("new", fieldValue(keyedChild, "name"), "Changed single-composition key was not applied")
    }

    @Test
    fun `set-request applies clears updates and creates in one round trip`() {
        val old = decodeTree(
            """
            |{
            |  "name": "Super Heroes",
            |  "person": [
            |    {
            |      "id": "$CLARK_ID",
            |      "first_name": "Clark",
            |      "last_name": "Kent",
            |      "hero_name": "Superman"
            |    },
            |    {
            |      "id": "$LOIS_ID",
            |      "first_name": "Lois",
            |      "last_name": "Lane"
            |    }
            |  ]
            |}
            """.trimMargin()
        )
        val new = decodeTree(
            """
            |{
            |  "name": "Super Heroes",
            |  "person": [
            |    {
            |      "id": "$CLARK_ID",
            |      "first_name": "Clark",
            |      "last_name": "Kent-Hero"
            |    },
            |    {
            |      "id": "$LOIS_ID",
            |      "first_name": "Lois",
            |      "last_name": "Lane"
            |    },
            |    {
            |      "id": "$JIMMY_ID",
            |      "first_name": "Jimmy",
            |      "last_name": "Olsen"
            |    }
            |  ]
            |}
            """.trimMargin()
        )
        // Clark's `hero_name` is cleared, his `last_name` is updated, and
        // Jimmy is created, all in one set-request. The equality
        // get-request omits the cleared field (see the first test).
        val getRequest = """
            |{
            |  "name": null,
            |  "person": [
            |    {
            |      "id": null,
            |      "first_name": null,
            |      "last_name": null
            |    }
            |  ]
            |}
        """.trimMargin()
        val response = setRequestRoundTrip(old, new, getRequest)
        assertTrue(equals(new, response), "Response differs from new")
        assertEquals("Kent-Hero", fieldValue(findPerson(response, CLARK_ID), "last_name"))
        assertEquals("Olsen", fieldValue(findPerson(response, JIMMY_ID), "last_name"))
        val clearCheckRequest = """
            |{
            |  "person": [
            |    {
            |      "id": null,
            |      "hero_name": null
            |    }
            |  ]
            |}
        """.trimMargin()
        val clearCheck = getTree(clearCheckRequest)
        assertNull(fieldValue(findPerson(clearCheck, CLARK_ID), "hero_name"))
    }

    // Helpers

    private fun decodeTree(json: String): MutableEntityModel {
        val tree = MutableEntityModel(mySqlAddressBookRootEntityMeta, null)
        decodeJsonStringIntoEntity(json, entity = tree)
        return tree
    }

    /**
     * Seeds the database with [old] as CREATE, applies
     * `difference(old, new).toSetRequest()`, and reads the tree back.
     */
    private fun setRequestRoundTrip(
        old: MutableEntityModel,
        new: MutableEntityModel,
        getRequestJson: String
    ): MutableEntityModel {
        setSetAux(old, SetAux.CREATE)
        val createResponse = set(old, setEntityDelegates, testDataSource, databasePrefix = "test", clock = clock)
        assertSetResponse(Response.Success, createResponse)

        val setRequest = difference(old, new, ::mySqlAddressBookRootEntityFactory).toSetRequest()
        val setResponse = set(setRequest, setEntityDelegates, testDataSource, databasePrefix = "test", clock = clock)
        assertSetResponse(Response.Success, setResponse)

        return getTree(getRequestJson)
    }

    /** Reads the tree back with `get` using the given get-request JSON. */
    private fun getTree(getRequestJson: String): MutableEntityModel {
        val getRequest = decodeTree(getRequestJson)
        val response = MutableEntityModel(mySqlAddressBookRootEntityMeta, null)
        val getResponse = get(getRequest, setEntityDelegates, getEntityDelegates, testDataSource, response, databasePrefix = "test")
        assertTrue(getResponse is Response.Success, "Get failed: $getResponse")
        return response
    }

    private fun findPerson(response: MutableEntityModel, id: String): EntityModel {
        val persons = response.getField("person") as? SetFieldModel
            ?: throw AssertionError("Response has no person field")
        return persons.values.map { it as EntityModel }.single { fieldValue(it, "id") == id }
    }

    private fun fieldValue(entity: EntityModel, fieldName: String): String? =
        ((entity.getField(fieldName) as? SingleFieldModel)?.value as? PrimitiveModel)?.value as? String

    /** Association target entities under the given root field (e.g. `person` under `person`). */
    private fun associationTargets(entity: EntityModel, associationName: String, rootFieldName: String): List<EntityModel> {
        val association = (entity.getField(associationName) as? SingleFieldModel)?.value as? AssociationModel
            ?: throw AssertionError("Entity has no association $associationName")
        val target = association.value
        val rootField = target.getField(rootFieldName) as? SetFieldModel
            ?: throw AssertionError("Association $associationName target has no $rootFieldName")
        return rootField.values.map { it as EntityModel }
    }
}
