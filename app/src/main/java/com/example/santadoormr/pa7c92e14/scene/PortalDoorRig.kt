package com.example.santadoormr.pa7c92e14.scene

import com.pico.spatial.core.annotation.ExperimentalSpatialApi
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.OpacityControllerComponent
import com.pico.spatial.core.ecs.PointLightComponent
import com.pico.spatial.core.ecs.PortalComponent
import com.pico.spatial.core.ecs.PortalCrossableComponent
import com.pico.spatial.core.ecs.PortalWorldComponent
import com.pico.spatial.core.ecs.SpotLightComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.PortalMaterial
import com.pico.spatial.core.ecs.resource.Resource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import kotlin.math.cos
import kotlin.math.sin

/**
 * Physical-door-aligned Spatial Portal Rig.
 *
 * Coordinate convention relative to [root]:
 * - Origin `(0, 0, 0)` is anchored strictly at the bottom-center threshold on the real FLOOR (`y = floorY`),
 *   eliminating floating door illusions.
 * - `+Z` points INTO the user's real living room.
 * - `-Z` extends OUTSIDE the user's real wall into the snowy Christmas night [portalWorld].
 */
@OptIn(ExperimentalSpatialApi::class)
class PortalDoorRig(
    initialWidth: Float = DEFAULT_DOOR_WIDTH,
    initialHeight: Float = DEFAULT_DOOR_HEIGHT,
) : AutoCloseable {

    private val ownedResources = mutableListOf<Resource>()

    val root = Entity().apply {
        setName("MagicDoorRoot")
        components.set(TransformComponent())
    }

    /** Virtual snowy Christmas porch world rendered ONLY through the physical door portal opening. */
    val portalWorld = Entity().apply {
        setName("NorthPolePortalWorld")
        components.set(TransformComponent())
        components.set(PortalWorldComponent())
    }

    /** Interactive frame shown while scanning / selecting a physical door in the room. */
    val doorSelectTarget = Entity().apply {
        setName("PhysicalDoorCandidate")
        components.set(TransformComponent())
    }

    /** Spatial audio emitter placed right at the center of the physical door panel. */
    val doorSoundEmitter = Entity().apply {
        setName("DoorSpatialAudioEmitter")
        components.set(TransformComponent())
    }

    /** Interactive glowing brass door handle that the user pinches/taps to open the door. */
    val doorHandleTarget = Entity().apply {
        setName("DoorBrassHandle")
        components.set(TransformComponent())
    }

    private val portalSurface = Entity().apply {
        setName("DoorPortalWindow")
        components.set(TransformComponent())
    }

    private val candidateVisualGroup = Entity().apply {
        setName("CandidateFrostHighlight")
        components.set(TransformComponent())
        components.set(OpacityControllerComponent(1.0f))
    }

    private val architecturalFrameGroup = Entity().apply {
        setName("ArchitecturalDoorCasing")
        components.set(TransformComponent())
    }

    private val doorHingePivot = Entity().apply {
        setName("DoorHingePivot")
        components.set(TransformComponent())
    }

    private val doorPanelGroup = Entity().apply {
        setName("CarvedFestiveDoorLeaf")
        components.set(TransformComponent())
    }

    private val wreathPivot = Entity().apply {
        setName("ChristmasWreathPivot")
        components.set(TransformComponent())
    }

    private val handleLatchPivot = Entity().apply {
        setName("DoorHandleLatchPivot")
        components.set(TransformComponent())
    }

    private val roomSpillLightEntity = Entity().apply {
        setName("RoomFloorWarmLightSpill")
        components.set(TransformComponent())
    }

    private val floorLightBeamGroup = Entity().apply {
        setName("FloorWarmLightMat")
        components.set(TransformComponent())
        components.set(OpacityControllerComponent(0.0f))
    }

    private val crossSnowflakes = mutableListOf<SnowParticleState>()
    private val outdoorSnowflakes = mutableListOf<SnowParticleState>()

    private lateinit var handleGlowMaterial: UnlitMaterial
    private lateinit var candidateGlowMaterial: UnlitMaterial

    var doorWidth: Float = initialWidth
        private set
    var doorHeight: Float = initialHeight
        private set

    private data class SnowParticleState(
        val entity: Entity,
        var x: Float,
        var y: Float,
        var z: Float,
        val speedY: Float,
        val driftZ: Float,
        val phase: Float,
        val spawnY: Float = y,
        val maxZ: Float = 2.35f,
        val fanSlope: Float = 0f,
        val baseScale: Float = 1f,
    )

    init {
        buildRig(initialWidth, initialHeight)
    }

    private fun <T : Resource> own(res: T): T {
        ownedResources.add(res)
        return res
    }

    private fun buildRig(width: Float, height: Float) {
        doorWidth = width.coerceIn(0.72f, 1.45f)
        doorHeight = height.coerceIn(1.75f, 2.45f)

        root.addChild(portalWorld)
        root.addChild(portalSurface)
        root.addChild(candidateVisualGroup)
        root.addChild(doorSelectTarget)
        root.addChild(architecturalFrameGroup)
        root.addChild(doorHingePivot)
        root.addChild(doorSoundEmitter)
        root.addChild(roomSpillLightEntity)
        root.addChild(floorLightBeamGroup)

        doorSoundEmitter.components.get<TransformComponent>()
            ?.setPosition(Vector3(0f, doorHeight * 0.54f, 0.03f))

        // 1. Portal Stencil Window matching the physical door dimensions
        val portalMesh = own(MeshResource.createPlane(doorWidth, doorHeight))
        val portalMaterial = own(PortalMaterial())
        portalSurface.components.set(ModelComponent(portalMesh, portalMaterial))
        portalSurface.components.set(
            PortalComponent(
                targetEntity = portalWorld,
                enable = false,
                doubleSide = false,
                allowClipping = true,
                allowEntityCrossing = true,
            )
        )
        portalSurface.components.get<TransformComponent>()
            ?.setPosition(Vector3(0f, doorHeight * 0.5f, -0.004f))

        // 2. Interactive Door Selection Target & Frost-Gold Scanning Frame
        buildCandidateFrame()

        // 3. Architectural Walnut Doorframe Casing (masks real/virtual seam & grounds threshold on floor)
        buildArchitecturalCasing()

        // 4. Hinged Festive Wooden Door Leaf + Wreath + Interactive Brass Handle
        buildHingedDoorLeaf()

        // 5. Snowy Christmas Night Porch inside PortalWorld (-Z behind the physical wall)
        buildSnowyNorthPolePorch()

        // 6. Cross-Reality Warm Light Spill & Snowflakes Crossing into Real Living Room (+Z)
        buildCrossRealityLightAndSnow()
    }

    private fun buildCandidateFrame() {
        candidateGlowMaterial = own(
            UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
                setBaseColor(Color4(0.45f, 0.88f, 1.0f, 0.85f))
            }
        )
        val goldAccentMat = own(
            UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
                setBaseColor(Color4(1.0f, 0.84f, 0.38f, 0.92f))
            }
        )

        val halfW = doorWidth * 0.5f
        val barThickness = 0.024f
        val cornerLen = 0.24f

        // 4 glowing frost-gold L-corners hugging the real door edges
        val corners = listOf(
            Triple(-halfW, 0.02f, 1f to 1f),
            Triple(halfW, 0.02f, -1f to 1f),
            Triple(-halfW, doorHeight - 0.02f, 1f to -1f),
            Triple(halfW, doorHeight - 0.02f, -1f to -1f),
        )
        corners.forEach { (cx, cy, dir) ->
            val hBar = Entity().apply {
                components.set(TransformComponent().apply {
                    setPosition(Vector3(cx + dir.first * cornerLen * 0.5f, cy, 0.025f))
                })
                components.set(
                    ModelComponent(
                        own(MeshResource.createBox(Vector3(cornerLen, barThickness, 0.012f), 0.004f)),
                        goldAccentMat,
                    )
                )
            }
            val vBar = Entity().apply {
                components.set(TransformComponent().apply {
                    setPosition(Vector3(cx, cy + dir.second * cornerLen * 0.5f, 0.025f))
                })
                components.set(
                    ModelComponent(
                        own(MeshResource.createBox(Vector3(barThickness, cornerLen, 0.012f), 0.004f)),
                        candidateGlowMaterial,
                    )
                )
            }
            candidateVisualGroup.addChild(hBar)
            candidateVisualGroup.addChild(vBar)
        }

        // Grounded floor alignment bar proving flush contact with real floor (y = 0.006m)
        val floorLine = Entity().apply {
            components.set(TransformComponent().apply {
                setPosition(Vector3(0f, 0.006f, 0.03f))
            })
            components.set(
                ModelComponent(
                    own(MeshResource.createBox(Vector3(doorWidth + 0.08f, 0.01f, 0.045f), 0.004f)),
                    goldAccentMat,
                )
            )
        }
        candidateVisualGroup.addChild(floorLine)

        // Subtle center reticle ring on the real door
        val centerRing = Entity().apply {
            components.set(TransformComponent().apply {
                setPosition(Vector3(0f, doorHeight * 0.52f, 0.028f))
            })
            components.set(
                ModelComponent(
                    own(MeshResource.createCylinder(0.008f, 0.09f)),
                    goldAccentMat,
                )
            )
            components.get<TransformComponent>()?.setEulerAngles(EulerAngles(90f, 0f, 0f))
        }
        candidateVisualGroup.addChild(centerRing)

        // Invisible / subtle frost hit target covering the physical door for Gaze & Pinch selection
        val subtleTintMat = own(
            UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
                setBaseColor(Color4(0.55f, 0.88f, 1.0f, 0.10f))
            }
        )
        doorSelectTarget.components.set(
            ModelComponent(own(MeshResource.createPlane(doorWidth, doorHeight)), subtleTintMat)
        )
        doorSelectTarget.components.get<TransformComponent>()
            ?.setPosition(Vector3(0f, doorHeight * 0.5f, 0.02f))
        doorSelectTarget.components.set(
            CollisionComponent(
                collisionShape = listOf(
                    own(ShapeResource.createBox(Vector3(doorWidth, doorHeight, 0.08f)))
                ),
                physicsMaterial = own(PhysicsMaterialResource()),
            )
        )
    }

    private fun buildArchitecturalCasing() {
        val walnutMat = own(
            PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(0.24f, 0.13f, 0.07f, 1f))
                setRoughness(0.58f)
                setMetallic(0.05f)
            }
        )
        val brassThresholdMat = own(
            PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(0.78f, 0.62f, 0.26f, 1f))
                setRoughness(0.30f)
                setMetallic(0.82f)
            }
        )
        val garlandGreenMat = own(
            PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(0.08f, 0.30f, 0.14f, 1f))
                setRoughness(0.75f)
                setMetallic(0.02f)
            }
        )
        val warmBulbMat = own(
            UnlitMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(1.0f, 0.88f, 0.48f, 1f))
            }
        )

        val jambWidth = 0.075f
        val jambDepth = 0.11f
        val halfW = doorWidth * 0.5f

        // Left & Right Door Jambs
        listOf(-1f, 1f).forEach { side ->
            val jamb = Entity().apply {
                components.set(TransformComponent().apply {
                    setPosition(Vector3(side * (halfW + jambWidth * 0.5f), doorHeight * 0.5f, 0.01f))
                })
                components.set(
                    ModelComponent(
                        own(MeshResource.createBox(Vector3(jambWidth, doorHeight + jambWidth, jambDepth), 0.008f)),
                        walnutMat,
                    )
                )
            }
            architecturalFrameGroup.addChild(jamb)
        }

        // Top Header Lintel
        val header = Entity().apply {
            components.set(TransformComponent().apply {
                setPosition(Vector3(0f, doorHeight + jambWidth * 0.5f, 0.012f))
            })
            components.set(
                ModelComponent(
                    own(MeshResource.createBox(Vector3(doorWidth + jambWidth * 2.4f, jambWidth * 1.15f, jambDepth * 1.15f), 0.01f)),
                    walnutMat,
                )
            )
        }
        architecturalFrameGroup.addChild(header)

        // Pine Garland & Warm Fairy Bulbs draped across the top lintel
        val garland = Entity().apply {
            components.set(TransformComponent().apply {
                setPosition(Vector3(0f, doorHeight + 0.035f, 0.072f))
                setEulerAngles(EulerAngles(0f, 0f, 90f))
            })
            components.set(
                ModelComponent(
                    own(MeshResource.createCapsule(doorWidth + 0.12f, 0.036f)),
                    garlandGreenMat,
                )
            )
        }
        architecturalFrameGroup.addChild(garland)

        val bulbMesh = own(MeshResource.createSphere(0.016f))
        for (i in -3..3) {
            val bulb = Entity().apply {
                components.set(TransformComponent().apply {
                    setPosition(Vector3(i * (doorWidth / 7.2f), doorHeight + 0.025f, 0.108f))
                })
                components.set(ModelComponent(bulbMesh, warmBulbMat))
            }
            architecturalFrameGroup.addChild(bulb)
        }

        // Grounded Brass Threshold Plate sitting flush on the real floor (y = 0.006m)
        val threshold = Entity().apply {
            components.set(TransformComponent().apply {
                setPosition(Vector3(0f, 0.006f, 0.005f))
            })
            components.set(
                ModelComponent(
                    own(MeshResource.createBox(Vector3(doorWidth + jambWidth * 2f, 0.012f, 0.12f), 0.003f)),
                    brassThresholdMat,
                )
            )
        }
        architecturalFrameGroup.addChild(threshold)
        architecturalFrameGroup.enabled = false
    }

    private fun buildHingedDoorLeaf() {
        val halfW = doorWidth * 0.5f
        // Hinge on left jamb; swings outward into the snowy porch (-Z) or inward cleanly
        doorHingePivot.components.get<TransformComponent>()
            ?.setPosition(Vector3(-halfW, 0f, 0.012f))

        doorHingePivot.addChild(doorPanelGroup)

        val oakMat = own(
            PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(0.36f, 0.19f, 0.10f, 1f))
                setRoughness(0.52f)
                setMetallic(0.04f)
            }
        )
        val trimPanelMat = own(
            PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(0.28f, 0.14f, 0.07f, 1f))
                setRoughness(0.48f)
                setMetallic(0.06f)
            }
        )
        val brassMat = own(
            PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(0.88f, 0.71f, 0.30f, 1f))
                setRoughness(0.24f)
                setMetallic(0.88f)
            }
        )

        // Main door slab positioned relative to left hinge
        val slab = Entity().apply {
            components.set(TransformComponent().apply {
                setPosition(Vector3(halfW, doorHeight * 0.5f, 0f))
            })
            components.set(
                ModelComponent(
                    own(MeshResource.createBox(Vector3(doorWidth - 0.008f, doorHeight - 0.012f, 0.044f), 0.006f)),
                    oakMat,
                )
            )
        }
        doorPanelGroup.addChild(slab)

        // Decorative raised molding panels on the door leaf
        listOf(doorHeight * 0.27f to doorHeight * 0.34f, doorHeight * 0.70f to doorHeight * 0.36f)
            .forEach { (centerY, panelH) ->
                val molding = Entity().apply {
                    components.set(TransformComponent().apply {
                        setPosition(Vector3(halfW, centerY, 0.025f))
                    })
                    components.set(
                        ModelComponent(
                            own(MeshResource.createBox(Vector3(doorWidth * 0.68f, panelH, 0.012f), 0.005f)),
                            trimPanelMat,
                        )
                    )
                }
                doorPanelGroup.addChild(molding)
            }

        // Festive Evergreen Wreath on the upper door center (vibrates when Santa knocks!)
        wreathPivot.components.get<TransformComponent>()
            ?.setPosition(Vector3(halfW, doorHeight * 0.68f, 0.042f))
        doorPanelGroup.addChild(wreathPivot)

        val pineMat = own(
            PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(0.09f, 0.34f, 0.16f, 1f))
                setRoughness(0.72f)
            }
        )
        val berryRedMat = own(
            PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(0.84f, 0.10f, 0.12f, 1f))
                setRoughness(0.28f)
            }
        )
        val wreathRingCount = 12
        val wreathRadius = 0.155f
        val puffMesh = own(MeshResource.createSphere(0.046f))
        val berryMesh = own(MeshResource.createSphere(0.016f))
        for (i in 0 until wreathRingCount) {
            val angle = (i.toFloat() / wreathRingCount) * (Math.PI * 2.0)
            val wx = cos(angle).toFloat() * wreathRadius
            val wy = sin(angle).toFloat() * wreathRadius
            val puff = Entity().apply {
                components.set(TransformComponent().apply { setPosition(Vector3(wx, wy, 0f)) })
                components.set(ModelComponent(puffMesh, pineMat))
            }
            wreathPivot.addChild(puff)
            if (i % 2 == 0) {
                val berry = Entity().apply {
                    components.set(TransformComponent().apply {
                        setPosition(Vector3(wx * 0.92f, wy * 0.92f, 0.036f))
                    })
                    components.set(ModelComponent(berryMesh, berryRedMat))
                }
                wreathPivot.addChild(berry)
            }
        }
        // Red velvet ribbon bow at top of wreath
        val bowCenter = Entity().apply {
            components.set(TransformComponent().apply {
                setPosition(Vector3(0f, wreathRadius, 0.04f))
            })
            components.set(
                ModelComponent(
                    own(MeshResource.createBox(Vector3(0.11f, 0.055f, 0.025f), 0.008f)),
                    berryRedMat,
                )
            )
        }
        wreathPivot.addChild(bowCenter)

        // Interactive Brass Door Handle & Glowing Halo on the right edge of the door
        val handleX = doorWidth - 0.11f
        val handleY = 0.98f
        handleLatchPivot.components.get<TransformComponent>()
            ?.setPosition(Vector3(handleX, handleY, 0.032f))
        doorPanelGroup.addChild(handleLatchPivot)

        val escutcheon = Entity().apply {
            components.set(TransformComponent().apply {
                setPosition(Vector3(handleX, handleY, 0.026f))
            })
            components.set(
                ModelComponent(
                    own(MeshResource.createBox(Vector3(0.055f, 0.17f, 0.012f), 0.006f)),
                    brassMat,
                )
            )
        }
        doorPanelGroup.addChild(escutcheon)

        val leverStem = Entity().apply {
            components.set(TransformComponent().apply {
                setPosition(Vector3(0f, 0f, 0.032f))
                setEulerAngles(EulerAngles(90f, 0f, 0f))
            })
            components.set(
                ModelComponent(own(MeshResource.createCylinder(0.064f, 0.014f)), brassMat)
            )
        }
        val leverGrip = Entity().apply {
            components.set(TransformComponent().apply {
                setPosition(Vector3(-0.055f, 0f, 0.062f))
                setEulerAngles(EulerAngles(0f, 0f, 90f))
            })
            components.set(
                ModelComponent(own(MeshResource.createCapsule(0.125f, 0.017f)), brassMat)
            )
        }
        handleLatchPivot.addChild(leverStem)
        handleLatchPivot.addChild(leverGrip)

        // Glowing golden halo ring around the door handle when ready for user to open
        handleGlowMaterial = own(
            UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
                setBaseColor(Color4(1.0f, 0.84f, 0.30f, 0.0f))
            }
        )
        doorHandleTarget.components.set(
            ModelComponent(own(MeshResource.createSphere(0.105f)), handleGlowMaterial)
        )
        doorHandleTarget.components.get<TransformComponent>()
            ?.setPosition(Vector3(-0.035f, 0f, 0.052f))
        doorHandleTarget.components.set(
            CollisionComponent(
                collisionShape = listOf(own(ShapeResource.createSphere(0.13f))),
                physicsMaterial = own(PhysicsMaterialResource()),
            )
        )
        handleLatchPivot.addChild(doorHandleTarget)

        doorHingePivot.enabled = false
    }

    private fun buildSnowyNorthPolePorch() {
        // Deep winter midnight blue backdrop enclosure (-Z) visible ONLY through the open portal
        val nightSkyMat = own(
            UnlitMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(0.035f, 0.075f, 0.175f, 1f))
            }
        )
        val snowMat = own(
            PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(0.93f, 0.96f, 1.0f, 1f))
                setRoughness(0.68f)
                setMetallic(0.02f)
            }
        )
        val porchWoodMat = own(
            PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(0.32f, 0.20f, 0.12f, 1f))
                setRoughness(0.62f)
            }
        )
        val pineDarkMat = own(
            PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(0.06f, 0.26f, 0.13f, 1f))
                setRoughness(0.76f)
            }
        )
        val starGoldMat = own(
            UnlitMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(1.0f, 0.90f, 0.52f, 1f))
            }
        )
        val warmLanternMat = own(
            UnlitMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(1.0f, 0.78f, 0.36f, 1f))
            }
        )

        // Sky enclosure walls inside PortalWorld so looking at steep parallax angles stays seamless
        val backWall = Entity().apply {
            components.set(TransformComponent().apply { setPosition(Vector3(0f, 1.8f, -4.4f)) })
            components.set(ModelComponent(own(MeshResource.createBox(Vector3(6.4f, 4.2f, 0.08f))), nightSkyMat))
        }
        val leftSkyWall = Entity().apply {
            components.set(TransformComponent().apply { setPosition(Vector3(-3.1f, 1.8f, -2.2f)) })
            components.set(ModelComponent(own(MeshResource.createBox(Vector3(0.08f, 4.2f, 4.5f))), nightSkyMat))
        }
        val rightSkyWall = Entity().apply {
            components.set(TransformComponent().apply { setPosition(Vector3(3.1f, 1.8f, -2.2f)) })
            components.set(ModelComponent(own(MeshResource.createBox(Vector3(0.08f, 4.2f, 4.5f))), nightSkyMat))
        }
        val ceilingSky = Entity().apply {
            components.set(TransformComponent().apply { setPosition(Vector3(0f, 3.85f, -2.2f)) })
            components.set(ModelComponent(own(MeshResource.createBox(Vector3(6.4f, 0.08f, 4.5f))), nightSkyMat))
        }
        portalWorld.addChild(backWall)
        portalWorld.addChild(leftSkyWall)
        portalWorld.addChild(rightSkyWall)
        portalWorld.addChild(ceilingSky)

        // Snowy ground & wooden porch deck FLUSH with user's real room floor (y = 0.0m!)
        val snowGround = Entity().apply {
            components.set(TransformComponent().apply { setPosition(Vector3(0f, -0.025f, -2.25f)) })
            components.set(ModelComponent(own(MeshResource.createBox(Vector3(6.2f, 0.05f, 4.4f))), snowMat))
        }
        val porchDeck = Entity().apply {
            components.set(TransformComponent().apply { setPosition(Vector3(0f, -0.008f, -0.85f)) })
            components.set(ModelComponent(own(MeshResource.createBox(Vector3(2.1f, 0.02f, 1.65f))), porchWoodMat))
        }
        portalWorld.addChild(snowGround)
        portalWorld.addChild(porchDeck)

        // Glowing Crescent Moon & Stars in the night sky outside your door
        val moon = Entity().apply {
            components.set(TransformComponent().apply { setPosition(Vector3(0.85f, 2.55f, -4.15f)) })
            components.set(ModelComponent(own(MeshResource.createSphere(0.22f)), starGoldMat))
        }
        portalWorld.addChild(moon)

        val starMesh = own(MeshResource.createSphere(0.022f))
        listOf(
            Vector3(-1.4f, 2.7f, -4.2f),
            Vector3(-0.7f, 2.35f, -4.2f),
            Vector3(-0.15f, 2.85f, -4.2f),
            Vector3(0.35f, 2.25f, -4.2f),
            Vector3(1.45f, 2.75f, -4.2f),
            Vector3(-1.1f, 2.05f, -4.2f),
        ).forEach { pos ->
            val star = Entity().apply {
                components.set(TransformComponent().apply { setPosition(pos) })
                components.set(ModelComponent(starMesh, starGoldMat))
            }
            portalWorld.addChild(star)
        }

        // Warm Brass Porch Lanterns flanking the outside of your door (casting warm amber light)
        listOf(-0.68f, 0.68f).forEach { lx ->
            val lantern = Entity().apply {
                components.set(TransformComponent().apply { setPosition(Vector3(lx, 1.72f, -0.45f)) })
                components.set(
                    ModelComponent(own(MeshResource.createBox(Vector3(0.11f, 0.18f, 0.11f), 0.015f)), warmLanternMat)
                )
                components.set(
                    PointLightComponent(Color4(1.0f, 0.76f, 0.40f, 1f), 900f, 4.5f)
                )
            }
            portalWorld.addChild(lantern)
        }

        // Snow-laden Evergreen Christmas Pine Trees outside on the snowy porch/yard
        listOf(
            Vector3(-1.05f, 0f, -2.05f) to 1.05f,
            Vector3(1.12f, 0f, -2.25f) to 1.18f,
            Vector3(-0.55f, 0f, -3.25f) to 1.32f,
            Vector3(0.65f, 0f, -3.45f) to 1.25f,
        ).forEach { (treePos, scale) ->
            portalWorld.addChild(createSnowyPineTree(treePos, scale, porchWoodMat, pineDarkMat, snowMat, starGoldMat))
        }

        // Falling snow inside the portal world
        val flakeMesh = own(MeshResource.createSphere(0.015f))
        val flakeMat = own(
            UnlitMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(0.96f, 0.98f, 1.0f, 1f))
            }
        )
        for (i in 0 until 26) {
            val sx = -1.6f + (i % 7) * 0.52f
            val sy = 0.25f + ((i * 37) % 100) / 100f * 2.35f
            val sz = -0.35f - ((i * 53) % 100) / 100f * 3.2f
            val flake = Entity().apply {
                components.set(TransformComponent().apply { setPosition(Vector3(sx, sy, sz)) })
                components.set(ModelComponent(flakeMesh, flakeMat))
            }
            portalWorld.addChild(flake)
            outdoorSnowflakes.add(
                SnowParticleState(
                    entity = flake,
                    x = sx,
                    y = sy,
                    z = sz,
                    speedY = 0.30f + (i % 5) * 0.06f,
                    driftZ = 0.24f + (i % 4) * 0.06f,
                    phase = i * 0.7f,
                )
            )
        }
    }

    private fun createSnowyPineTree(
        position: Vector3,
        scale: Float,
        trunkMat: PhysicallyBasedMaterial,
        pineMat: PhysicallyBasedMaterial,
        snowMat: PhysicallyBasedMaterial,
        starMat: UnlitMaterial,
    ): Entity {
        val tree = Entity().apply {
            components.set(TransformComponent().apply {
                setPosition(position)
                setScaleVector(Vector3(scale))
            })
        }
        val trunk = Entity().apply {
            components.set(TransformComponent().apply { setPosition(Vector3(0f, 0.22f, 0f)) })
            components.set(ModelComponent(own(MeshResource.createCylinder(0.44f, 0.08f)), trunkMat))
        }
        tree.addChild(trunk)

        listOf(
            Triple(0.62f, 0.72f, 0.46f),
            Triple(1.06f, 0.62f, 0.36f),
            Triple(1.44f, 0.50f, 0.25f),
        ).forEach { (cy, h, r) ->
            val cone = Entity().apply {
                components.set(TransformComponent().apply { setPosition(Vector3(0f, cy, 0f)) })
                components.set(ModelComponent(own(MeshResource.createCone(h, r)), pineMat))
            }
            val snowCap = Entity().apply {
                components.set(TransformComponent().apply { setPosition(Vector3(0f, cy + 0.04f, 0f)) })
                components.set(ModelComponent(own(MeshResource.createCone(h * 0.55f, r * 0.72f)), snowMat))
            }
            tree.addChild(cone)
            tree.addChild(snowCap)
        }

        val topper = Entity().apply {
            components.set(TransformComponent().apply { setPosition(Vector3(0f, 1.74f, 0f)) })
            components.set(ModelComponent(own(MeshResource.createSphere(0.048f)), starMat))
        }
        tree.addChild(topper)
        return tree
    }

    private fun buildCrossRealityLightAndSnow() {
        // Warm golden Spotlight spilling FROM the open doorway ONTO the user's real room floor (+Z)
        roomSpillLightEntity.components.get<TransformComponent>()?.apply {
            setPosition(Vector3(0f, doorHeight * 0.88f, -0.25f))
            setEulerAngles(EulerAngles(-32f, 180f, 0f))
        }
        roomSpillLightEntity.components.set(
            SpotLightComponent(
                Color4(1.0f, 0.82f, 0.48f, 1f),
                0f,
                4.2f,
                22f,
                54f,
                true,
            )
        )

        // Softly feathered elliptical warm threshold light pool (replaces harsh yellow rectangular carpet stripe!)
        val spillCoreMat = own(
            UnlitMaterial.create(BlendingMode.ADD).apply {
                setBaseColor(Color4(1.0f, 0.84f, 0.48f, 0.052f))
            }
        )
        val spillMidMat = own(
            UnlitMaterial.create(BlendingMode.ADD).apply {
                setBaseColor(Color4(1.0f, 0.78f, 0.38f, 0.032f))
            }
        )
        val spillSoftEdgeMat = own(
            UnlitMaterial.create(BlendingMode.ADD).apply {
                setBaseColor(Color4(1.0f, 0.72f, 0.30f, 0.016f))
            }
        )

        val coreW = doorWidth * 0.78f
        val midW = doorWidth * 0.98f
        val outerW = doorWidth * 1.18f
        val coreSpill = Entity().apply {
            components.set(TransformComponent().apply {
                setPosition(Vector3(0f, 0.0035f, 0.34f))
                setEulerAngles(EulerAngles(-90f, 0f, 0f))
            })
            components.set(
                ModelComponent(own(MeshResource.createPlane(coreW, 0.62f, coreW * 0.48f)), spillCoreMat)
            )
        }
        val innerSpill = Entity().apply {
            components.set(TransformComponent().apply {
                setPosition(Vector3(0f, 0.003f, 0.50f))
                setEulerAngles(EulerAngles(-90f, 0f, 0f))
            })
            components.set(
                ModelComponent(own(MeshResource.createPlane(midW, 0.94f, midW * 0.48f)), spillMidMat)
            )
        }
        val outerSpill = Entity().apply {
            components.set(TransformComponent().apply {
                setPosition(Vector3(0.02f, 0.002f, 0.68f))
                setEulerAngles(EulerAngles(-90f, 0f, 0f))
            })
            components.set(
                ModelComponent(own(MeshResource.createPlane(outerW, 1.28f, outerW * 0.48f)), spillSoftEdgeMat)
            )
        }
        floorLightBeamGroup.addChild(coreSpill)
        floorLightBeamGroup.addChild(innerSpill)
        floorLightBeamGroup.addChild(outerSpill)
        floorLightBeamGroup.enabled = false

        // Cross-threshold 3D snowflakes with PortalCrossableComponent that blow from deep inside
        // the snowy North Pole portal (-Z) right through the open physical doorway into the real room (+Z)!
        val crossFlakeMesh = own(MeshResource.createSphere(0.0085f))
        val crossFlakeMat = own(
            UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
                setBaseColor(Color4(0.95f, 0.98f, 1.0f, 0.90f))
            }
        )
        val crossCount = 36
        for (i in 0 until crossCount) {
            val s1 = ((i * 73 + 17) % 97) / 97f
            val s2 = ((i * 41 + 29) % 89) / 89f
            val s3 = ((i * 59 + 11) % 83) / 83f
            val sx = (s1 - 0.5f) * (doorWidth * 0.80f)
            val spawnY = 0.52f + s2 * (doorHeight - 0.66f)
            val maxZ = 2.05f + s3 * 0.65f
            // Distribute initial Z across full [-1.35m .. maxZ] span so wind stream is continuous immediately
            val initProgress = (i * 0.61803395f) % 1f
            val sz = -1.35f + initProgress * (maxZ + 1.35f)
            val sy = (spawnY - initProgress * 0.55f).coerceAtLeast(0.15f)
            val fanSlope = (sx / (doorWidth * 0.42f)) * 0.42f + (s3 - 0.5f) * 0.24f
            val baseScale =
                when {
                    i % 7 == 0 -> 1.32f
                    i % 3 == 1 -> 0.96f
                    else -> 0.68f
                }
            val flake = Entity().apply {
                components.set(
                    TransformComponent().apply {
                        setPosition(Vector3(sx, sy, sz))
                        setScaleVector(Vector3(baseScale))
                    }
                )
                components.set(ModelComponent(crossFlakeMesh, crossFlakeMat))
                components.set(PortalCrossableComponent())
                enabled = false
            }
            portalWorld.addChild(flake)
            crossSnowflakes.add(
                SnowParticleState(
                    entity = flake,
                    x = sx,
                    y = sy,
                    z = sz,
                    speedY = 0.16f + (i % 4) * 0.045f,
                    driftZ = 0.68f + (i % 5) * 0.11f,
                    phase = i * 0.91f,
                    spawnY = spawnY,
                    maxZ = maxZ,
                    fanSlope = fanSlope,
                    baseScale = baseScale,
                )
            )
        }
    }

    /** Configures visual mode between Scanning/Candidate selection vs Locked Magic Door. */
    fun setDoorLockedState(locked: Boolean) {
        candidateVisualGroup.enabled = !locked
        doorSelectTarget.enabled = !locked

        architecturalFrameGroup.enabled = locked
        doorHingePivot.enabled = locked
        portalSurface.components[PortalComponent::class.java]?.enable = locked
    }

    /** Pulse animation while scanning/previewing a real door in the user's room. */
    fun updateScanningPulse(timeSeconds: Float) {
        val pulse = 0.62f + 0.38f * (0.5f + 0.5f * sin(timeSeconds * 3.2f))
        candidateVisualGroup.components.get<OpacityControllerComponent>()?.opacity = pulse
    }

    /** Subtle physical vibration on the door panel, wreath, and brass handle when Santa knocks! */
    fun applyKnockVibration(knockIntensity: Float, timeSeconds: Float) {
        val doorZOffset = 0.012f + knockIntensity * 0.008f * sin(timeSeconds * 58f)
        doorHingePivot.components.get<TransformComponent>()
            ?.setPosition(Vector3(-doorWidth * 0.5f, 0f, doorZOffset))
        val wreathSwing = knockIntensity * 6.5f * sin(timeSeconds * 24f)
        wreathPivot.components.get<TransformComponent>()
            ?.setEulerAngles(EulerAngles(0f, 0f, wreathSwing))
    }

    /** Highlights the brass door handle when waiting for the user to twist & open the door. */
    fun setHandleInviteGlow(enabled: Boolean, timeSeconds: Float) {
        val alpha = if (enabled) 0.26f + 0.20f * (0.5f + 0.5f * sin(timeSeconds * 4.5f)) else 0.0f
        handleGlowMaterial.setBaseColor(Color4(1.0f, 0.84f, 0.30f, alpha))
        val jiggle = if (enabled) 4.0f * sin(timeSeconds * 6.0f) else 0f
        handleLatchPivot.components.get<TransformComponent>()
            ?.setEulerAngles(EulerAngles(0f, 0f, jiggle))
    }

    /**
     * Updates the door opening angle (`0f..104f` degrees), latch press, floor warm-light spill,
     * and snow particles drifting from the portal into the user's real room.
     */
    fun updateDoorOpenAndEnvironment(
        openProgress: Float,
        latchPressProgress: Float,
        dtSeconds: Float,
        timeSeconds: Float,
        celebrationFocus: Float = 0f,
    ) {
        val clampedOpen = openProgress.coerceIn(0f, 1f)
        // Smooth cubic ease-out door swing outward (-102 deg) so it never hits furniture inside the room!
        val eased = 1f - (1f - clampedOpen) * (1f - clampedOpen) * (1f - clampedOpen)
        val doorYawDeg = eased * 102f
        doorHingePivot.components.get<TransformComponent>()?.apply {
            setPosition(Vector3(-doorWidth * 0.5f, 0f, 0.012f))
            setEulerAngles(EulerAngles(0f, doorYawDeg, 0f))
        }

        val latchAngle = -28f * latchPressProgress.coerceIn(0f, 1f)
        handleLatchPivot.components.get<TransformComponent>()
            ?.setEulerAngles(EulerAngles(0f, 0f, latchAngle))

        // Ramp up warm golden porch light spilling onto the real physical floor, then softly attenuate
        // during snow-globe celebration so the glowing crystal globe & character remain the visual focus.
        val focusAtten = 1f - 0.58f * celebrationFocus.coerceIn(0f, 1f)
        floorLightBeamGroup.enabled = eased > 0.02f
        floorLightBeamGroup.components.get<OpacityControllerComponent>()?.opacity = eased * focusAtten
        floorLightBeamGroup.components.get<TransformComponent>()
            ?.setScaleVector(Vector3(0.88f + 0.18f * eased, 1f, 0.45f + 0.55f * eased))

        roomSpillLightEntity.components[SpotLightComponent::class.java]?.intensity =
            (1850f - 650f * celebrationFocus.coerceIn(0f, 1f)) * eased

        // Animate outdoor portal snow slanting forward toward the open doorway
        outdoorSnowflakes.forEach { s ->
            s.y -= s.speedY * dtSeconds
            s.z += s.driftZ * dtSeconds
            if (s.y < 0.05f || s.z > -0.18f) {
                s.y = 2.45f
                s.z = -3.45f + ((s.phase * 17f) % 1.0f) * 1.35f
            }
            val swayX = s.x + 0.09f * sin(timeSeconds * 1.45f + s.phase)
            s.entity.components.get<TransformComponent>()?.setPosition(Vector3(swayX, s.y, s.z))
        }

        // Animate cross-threshold snow gusting from inside the portal (-Z) through the open doorway
        // and fanning out in a 3D winter draft cone across the user's real room (+Z)!
        val snowActive = eased > 0.14f
        val doorSwingRush = 1.0f + 0.55f * sin(clampedOpen * Math.PI.toFloat())
        val celebCalm = 1.0f - 0.26f * celebrationFocus.coerceIn(0f, 1f)
        val gustSpeedMult = doorSwingRush * celebCalm
        crossSnowflakes.forEach { s ->
            s.entity.enabled = snowActive
            if (snowActive) {
                s.y -= s.speedY * celebCalm * dtSeconds
                s.z += s.driftZ * gustSpeedMult * dtSeconds
                if (s.y < 0.08f || s.z > s.maxZ) {
                    s.y = s.spawnY
                    s.z = -1.35f
                }
                // Strictly bounded inside doorway aperture while z <= 0.03m; fans outward once inside the room!
                val roomZ = (s.z - 0.03f).coerceAtLeast(0f)
                val gustSwayX = (0.035f + 0.065f * roomZ.coerceAtMost(1.8f)) * cos(timeSeconds * 1.75f + s.phase)
                val gustLiftY = 0.045f * sin(timeSeconds * 1.35f + s.phase * 1.3f) * roomZ.coerceAtMost(1.4f)
                val posX = s.x + s.fanSlope * roomZ + gustSwayX
                val posY = (s.y + gustLiftY).coerceAtLeast(0.06f)

                val birthFade = ((s.z + 1.35f) / 0.35f).coerceIn(0.05f, 1f)
                val roomFade = ((s.maxZ - s.z) / 0.55f).coerceIn(0f, 1f)
                val floorFade = ((posY - 0.08f) / 0.24f).coerceIn(0f, 1f)
                val flakeScale = (s.baseScale * celebCalm * birthFade * roomFade * floorFade).coerceAtLeast(0.001f)

                s.entity.components.get<TransformComponent>()?.apply {
                    setPosition(Vector3(posX, posY, s.z))
                    setScaleVector(Vector3(flakeScale))
                }
            }
        }
    }

    override fun close() {
        runCatching { root.destroy(true) }
        ownedResources.forEach { res -> runCatching { res.close() } }
        ownedResources.clear()
    }

    companion object {
        const val DEFAULT_DOOR_WIDTH = 0.92f
        const val DEFAULT_DOOR_HEIGHT = 2.08f
    }
}
